package com.insure.platform.payment;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.PaySignatures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.client.ResourceAccessException;

import static com.insure.platform.payment.PaymentData.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PaymentFlowTest {
    private final PayGateway gateway = mock(PayGateway.class);
    private final RecheckQueue queue = mock(RecheckQueue.class);
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicInteger policyRequests = new AtomicInteger();
    private JdbcTemplate jdbc;
    private PaymentStore store;
    private PaySignatures signatures;
    private BankBindChannel bank;
    private JdPayChannel jd;
    private CallbackProcessor callbacks;
    private PaymentRecovery recovery;

    @BeforeEach
    void setup() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000";
        var source = new DriverManagerDataSource(url, "sa", "");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE t_insure_order(order_no VARCHAR(64) PRIMARY KEY,user_id VARCHAR(64),premium DECIMAL(12,2),order_status VARCHAR(24))");
        jdbc.execute("""
                CREATE TABLE t_payment_order(id BIGINT AUTO_INCREMENT PRIMARY KEY,pay_no VARCHAR(64) UNIQUE,biz_order_no VARCHAR(64) UNIQUE,
                channel_code VARCHAR(24),agreement_no VARCHAR(64),amount DECIMAL(12,2),pay_status VARCHAR(16),channel_trade_no VARCHAR(96) UNIQUE,
                fail_reason VARCHAR(255),paid_at TIMESTAMP,updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)
                """);
        jdbc.execute("""
                CREATE TABLE t_pay_callback_log(id BIGINT AUTO_INCREMENT PRIMARY KEY,channel_code VARCHAR(32),pay_no VARCHAR(64),channel_trade_no VARCHAR(96),
                raw_body TEXT,verify_status VARCHAR(16),handle_status VARCHAR(16),trace_id VARCHAR(128),created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)
                """);
        jdbc.execute("CREATE TABLE t_user_bank_card(user_id VARCHAR(64),bank_code VARCHAR(32),card_no_mask VARCHAR(32),agreement_no VARCHAR(64) UNIQUE,bind_status VARCHAR(16))");
        newOrder("O1");
        store = new PaymentStore(jdbc, new DataSourceTransactionManager(source));
        var p = new Properties();
        try (var stream = new ClassPathResource("demo-payment-keys.properties").getInputStream()) {
            p.load(stream);
        }
        signatures = new PaySignatures(p.getProperty("demo.pay.merchant-private"), p.getProperty("demo.pay.merchant-public"),
                p.getProperty("demo.pay.bank-private"), p.getProperty("demo.pay.bank-public"), p.getProperty("demo.pay.jd-key"));
        bank = new BankBindChannel(store, signatures, gateway, queue);
        jd = new JdPayChannel(store, signatures, gateway, queue);
        var factory = new PayChannelFactory(List.of(bank, jd));
        var settlement = new PaymentSettlement(store, order -> {
            assertThat(jdbc.queryForObject("SELECT order_status FROM t_insure_order WHERE order_no=?", String.class, order)).isEqualTo("PAID");
            policyRequests.incrementAndGet();
        });
        callbacks = new CallbackProcessor(new CallbackAudit(jdbc), factory, settlement, json);
        recovery = new PaymentRecovery(store, factory, settlement, queue);
    }

    private void newOrder(String id) {
        jdbc.update("INSERT INTO t_insure_order VALUES(?,?,?,?)", id, "U1", new BigDecimal("120.05"), "WAIT_PAY");
    }

    private Map<String,Object> jdResult(String payNo, String tradeNo, long cents) {
        Map<String,Object> result = new HashMap<>(Map.of("pay_no", payNo, "channel_trade_no", tradeNo,
                "amount_fen", cents, "trade_status", "TRADE_SUCCESS"));
        result.put("sign", signatures.signResponse("JD_PAY", result));
        return result;
    }

    private <T> List<T> concurrently(int count, Callable<T> operation) throws Exception {
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(count)) {
            var tasks = new ArrayList<java.util.concurrent.Future<T>>();
            for (int i = 0; i < count; i++) {
                tasks.add(pool.submit(() -> { gate.await(); return operation.call(); }));
            }
            gate.countDown();
            var results = new ArrayList<T>();
            for (var task : tasks) results.add(task.get(15, java.util.concurrent.TimeUnit.SECONDS));
            return results;
        }
    }

    @Test
    void lockAspectWrapsInheritedTemplateAndReleasesAfterDatabaseCommit() throws Exception {
        RedissonClient redis = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        var held = new AtomicBoolean();
        when(redis.getLock("lock:pay:biz:O1")).thenReturn(lock);
        when(lock.tryLock(8, TimeUnit.SECONDS)).thenAnswer(call -> held.compareAndSet(false, true));
        doAnswer(call -> { held.set(false); return null; }).when(lock).unlock();
        doAnswer(call -> {
            assertThat(held).isTrue();
            // 另一条 JDBC 连接能看到 PAYING，说明网关调用前短事务已经提交。
            assertThat(store.view("O1").payStatus()).isEqualTo("PAYING");
            return null;
        }).when(gateway).submit(eq("/mock/jd"), anyMap());
        var proxy = new AspectJProxyFactory(jd);
        proxy.addAspect(new PayLockAspect(redis));
        JdPayChannel channel = proxy.getProxy();
        assertThat(channel.pay("O1", null).payStatus()).isEqualTo("PAYING");
        assertThat(held).isFalse();
        verify(lock).unlock();
    }

    @Test
    void concurrentClicksAndCallbacksCommitOnePaymentAndOnePolicyRequest() throws Exception {
        // 直接并发调用服务，验证即使没有 AOP 外层锁，支付数据库约束和状态 CAS 仍能兜底。
        var rows = concurrently(10, () -> jd.pay("O1", null));
        assertThat(rows).extracting(Row::payNo).containsOnly(rows.getFirst().payNo());
        verify(gateway, times(1)).submit(eq("/mock/jd"), argThat(m -> signatures.verifyRequest("JD_PAY", m) && m.get("amount_fen").equals(12005L)));
        verify(queue, times(1)).schedule(rows.getFirst().payNo());
        String raw = json.writeValueAsString(jdResult(rows.getFirst().payNo(), "TRADE_1", 12005));
        var acknowledgements = concurrently(5, () -> callbacks.process("JD_PAY", raw));
        assertThat(acknowledgements).containsOnly(Map.of("code", "SUCCESS"));
        var view = store.view("O1");
        assertThat(view.payStatus()).isEqualTo("SUCCESS");
        assertThat(view.callbacks()).extracting(Audit::verifyStatus).containsOnly("PASS");
        assertThat(view.callbacks()).extracting(Audit::handleStatus).containsExactlyInAnyOrder("SUCCESS","DUPLICATE","DUPLICATE","DUPLICATE","DUPLICATE");
        assertThat(policyRequests).hasValue(1);
    }

    @Test
    void rejectsWrongSignatureWrongAmountAndUnknownTradeOwner() throws Exception {
        var row = jd.pay("O1", null);
        var forged = jdResult(row.payNo(), "TX", 12005);
        forged.put("sign", "invalid");
        assertThatThrownBy(() -> callbacks.process("JD_PAY", json.writeValueAsString(forged)))
                .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_SIGNATURE));
        var wrong = jdResult(row.payNo(), "TX", 1);
        assertThatThrownBy(() -> callbacks.process("JD_PAY", json.writeValueAsString(wrong))).isInstanceOf(BizException.class);
        assertThat(store.view("O1").callbacks()).extracting(Audit::verifyStatus).containsExactly("FAIL","PASS");
        assertThat(store.view("O1").payStatus()).isEqualTo("PAYING");
        callbacks.process("JD_PAY", json.writeValueAsString(jdResult(row.payNo(), "TX", 12005)));
        newOrder("O2");
        var second = jd.pay("O2", null);
        assertThatThrownBy(() -> callbacks.process("JD_PAY", json.writeValueAsString(jdResult(second.payNo(), "TX", 12005))))
                .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.PAYMENT_CONFLICT));
        assertThat(store.view("O2").payStatus()).isEqualTo("PAYING");
        assertThat(policyRequests).hasValue(1);
    }

    @Test
    void usesOwnedAgreementAndCurrencyYuanAndPersistsOnlyMask() throws Exception {
        var other = store.bind("U2", "TEST", "6222020101012345");
        assertThatThrownBy(() -> bank.pay("O1", other.agreementNo())).isInstanceOf(BizException.class);
        var mine = store.bind("U1", "TEST", "6222020101012345");
        assertThat(mine.cardNoMask()).isEqualTo("622202******2345");
        var row = bank.pay("O1", mine.agreementNo());
        verify(gateway).submit(eq("/mock/bank"), argThat(m -> signatures.verifyRequest("BANK_BIND_PAY", m) && "120.05".equals(m.get("amount"))));
        var result = new HashMap<String,Object>(Map.of("payNo", row.payNo(), "channelTradeNo", "BANK_TX", "amount", "120.05", "statusCode", "0000"));
        result.put("sign", signatures.signResponse("BANK_BIND_PAY", result));
        assertThat(callbacks.process("BANK_BIND_PAY", json.writeValueAsString(result))).isEqualTo(Map.of("statusCode","0000"));
        assertThatThrownBy(() -> jd.pay("O1", null)).isInstanceOf(BizException.class);
    }

    @Test
    void failedMainOrderCasRollsBackPaymentAndPreservesErrorAudit() throws Exception {
        var row = jd.pay("O1", null);
        jdbc.update("UPDATE t_insure_order SET order_status='CLOSED' WHERE order_no='O1'");
        assertThatThrownBy(() -> callbacks.process("JD_PAY", json.writeValueAsString(jdResult(row.payNo(), "JD_TX", 12005))))
                .isInstanceOf(BizException.class);
        assertThat(store.view("O1").payStatus()).isEqualTo("PAYING");
        assertThat(store.view("O1").callbacks()).extracting(Audit::handleStatus).containsExactly("ERROR");
        assertThat(policyRequests).hasValue(0);
    }

    @Test
    void terminalFailureClosesOrderAndRejectsALaterConflictingSuccess() throws Exception {
        var row = jd.pay("O1", null);
        var failed = jdResult(row.payNo(), "TX_1", 12005);
        failed.put("trade_status", "TRADE_FAILED");
        failed.put("sign", signatures.signResponse("JD_PAY", failed));
        String raw = json.writeValueAsString(failed);
        callbacks.process("JD_PAY", raw);
        callbacks.process("JD_PAY", raw);
        assertThat(store.view("O1").payStatus()).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT order_status FROM t_insure_order WHERE order_no='O1'", String.class)).isEqualTo("CLOSED");
        assertThatThrownBy(() -> callbacks.process("JD_PAY", json.writeValueAsString(jdResult(row.payNo(), "TX_1", 12005))))
                .isInstanceOf(BizException.class);
        assertThat(policyRequests).hasValue(0);
    }

    @Test
    void uncertainSubmissionIsRecoveredUsingTheOriginalPaymentNumberAndSignedQuery() {
        doThrow(new ResourceAccessException("timeout")).doNothing().when(gateway).submit(eq("/mock/jd"), anyMap());
        var row = jd.pay("O1", null);
        assertThat(row.payStatus()).isEqualTo("PAYING");
        when(queue.poll()).thenReturn(row.payNo(), null, row.payNo(), null);
        when(gateway.query("/mock/jd", row.payNo())).thenReturn(Optional.empty(), Optional.of(jdResult(row.payNo(), "JD_TX", 12005)));
        recovery.consume();
        verify(gateway, times(2)).submit(eq("/mock/jd"), argThat(m -> row.payNo().equals(m.get("pay_no"))));
        recovery.consume();
        assertThat(store.view("O1").payStatus()).isEqualTo("SUCCESS");
        assertThat(store.view("O1").callbacks()).isEmpty();
        assertThat(policyRequests).hasValue(1);
    }
}
