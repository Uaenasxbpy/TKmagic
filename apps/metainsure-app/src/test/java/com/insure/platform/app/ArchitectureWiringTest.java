package com.insure.platform.app;

import com.insure.platform.app.config.PaymentCryptoConfig;
import com.insure.platform.common.crypto.ChannelSignatureService;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.model.OrderStatus;
import com.insure.platform.common.model.PayStatus;
import com.insure.platform.common.model.Terminal;
import com.insure.platform.order.application.InsureOrderService;
import com.insure.platform.order.application.OrderPaymentPortAdapter;
import com.insure.platform.order.application.OrderProcessor;
import com.insure.platform.order.domain.InsureOrderBO;
import com.insure.platform.order.persistence.OrderRepository;
import com.insure.platform.payment.application.PaymentQueryPortAdapter;
import com.insure.platform.payment.domain.PaymentData;
import com.insure.platform.payment.persistence.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** 验证主应用装配下订单域与支付域通过 Port 契约协同工作，以及商户侧密钥隔离边界。 */
class ArchitectureWiringTest {
    private JdbcTemplate jdbc;
    private OrderRepository orderRepository;
    private PaymentRepository paymentRepository;
    private InsureOrderService orderService;

    @BeforeEach
    void setup() {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        var ds = new DriverManagerDataSource(url, "sa", "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE t_insure_order(
                    id BIGINT AUTO_INCREMENT PRIMARY KEY, order_no VARCHAR(64) UNIQUE, product_code VARCHAR(64),
                    config_version INT, terminal VARCHAR(24), user_id VARCHAR(64), insured_name VARCHAR(128),
                    insured_id_card VARCHAR(32), insured_age INT, coverage_amount DECIMAL(14,2), premium DECIMAL(12,2),
                    ext_fields_json TEXT, request_snapshot_json TEXT, order_status VARCHAR(24),
                    underwrite_no VARCHAR(64), policy_no VARCHAR(64), bridge_retry_at TIMESTAMP)
                """);
        jdbc.execute("""
                CREATE TABLE t_payment_order(
                    id BIGINT AUTO_INCREMENT PRIMARY KEY, pay_no VARCHAR(64) UNIQUE, biz_order_no VARCHAR(64) UNIQUE,
                    channel_code VARCHAR(24), agreement_no VARCHAR(64), amount DECIMAL(12,2), pay_status VARCHAR(16),
                    channel_trade_no VARCHAR(96) UNIQUE, fail_reason VARCHAR(255), paid_at TIMESTAMP,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)
                """);
        jdbc.execute("CREATE TABLE t_user_bank_card(user_id VARCHAR(64),bank_code VARCHAR(32),card_no_mask VARCHAR(32),agreement_no VARCHAR(64) UNIQUE,bind_status VARCHAR(16))");
        jdbc.execute("CREATE TABLE t_pay_callback_log(id BIGINT AUTO_INCREMENT PRIMARY KEY,channel_code VARCHAR(32),pay_no VARCHAR(64),channel_trade_no VARCHAR(96),raw_body TEXT,verify_status VARCHAR(16),handle_status VARCHAR(16),trace_id VARCHAR(128),created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

        orderRepository = new OrderRepository(jdbc);
        var orderPaymentPort = new OrderPaymentPortAdapter(orderRepository);
        paymentRepository = new PaymentRepository(jdbc, new DataSourceTransactionManager(ds), orderPaymentPort);
        var paymentQueryPort = new PaymentQueryPortAdapter(paymentRepository);

        var beans = new StaticListableBeanFactory();
        beans.addBean("paymentQueryPort", paymentQueryPort);
        orderService = new InsureOrderService(null, null, orderRepository, mock(OrderProcessor.class),
                new ObjectMapper(), beans.getBeanProvider(com.insure.platform.common.spi.PaymentQueryPort.class));
    }

    private void seedWaitPayOrder(String orderNo, String userId, String premium, String underwriteNo) {
        jdbc.update("""
                INSERT INTO t_insure_order(order_no, product_code, config_version, terminal, user_id, insured_name,
                    insured_id_card, insured_age, coverage_amount, premium, ext_fields_json, request_snapshot_json,
                    order_status, underwrite_no)
                VALUES (?, 'MED', 1, 'H5', ?, '测试人', '11010519491231002X', 30, 100000.00, ?, '{}', '{}', 'WAIT_PAY', ?)
                """, orderNo, userId, new BigDecimal(premium), underwriteNo);
    }

    @Test
    void orderAndPaymentCollaborateViaPortsWithoutCrossTableSql() {
        seedWaitPayOrder("ORD_PORT_1", "U1", "88.50", "UW_1");

        // 支付前通过 PaymentQueryPort 查询到的 payStatus 为 null
        assertThat(orderService.getOrder("ORD_PORT_1").payStatus()).isNull();

        // 通过 OrderPaymentPort 锁定并开立支付流水
        var opened = paymentRepository.open("ORD_PORT_1", ChannelSignatureService.CHANNEL_JD_PAY, null);
        assertThat(opened.dispatch()).isTrue();
        assertThat(orderService.getOrder("ORD_PORT_1").payStatus()).isEqualTo(PayStatus.PAYING);

        // 支付结算通过 OrderPaymentPort 同事务推进订单状态
        boolean shouldIssue = paymentRepository.settle(
                ChannelSignatureService.CHANNEL_JD_PAY,
                new PaymentData.Notice(opened.row().payNo(), "TX_PORT_1", new BigDecimal("88.50"), "SUCCESS"),
                null);
        assertThat(shouldIssue).isTrue();
        var view = orderService.getOrder("ORD_PORT_1");
        assertThat(view.orderStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(view.payStatus()).isEqualTo(PayStatus.SUCCESS);
    }

    @Test
    void orderStatusConflictRollsBackPaymentTransactionThroughPort() {
        seedWaitPayOrder("ORD_PORT_2", "U1", "50.00", "UW_2");
        var opened = paymentRepository.open("ORD_PORT_2", ChannelSignatureService.CHANNEL_JD_PAY, null);
        jdbc.update("UPDATE t_insure_order SET order_status='CLOSED' WHERE order_no='ORD_PORT_2'");

        assertThatThrownBy(() -> paymentRepository.settle(
                ChannelSignatureService.CHANNEL_JD_PAY,
                new PaymentData.Notice(opened.row().payNo(), "TX_PORT_2", new BigDecimal("50.00"), "SUCCESS"),
                null)).isInstanceOf(BizException.class);
        assertThat(orderService.getOrder("ORD_PORT_2").payStatus()).isEqualTo(PayStatus.PAYING);
    }

    @Test
    void merchantCryptoConfigDoesNotHoldChannelPrivateKey() throws Exception {
        var props = new Properties();
        try (var stream = new ClassPathResource("payment-merchant-keys.properties").getInputStream()) {
            props.load(stream);
        }
        assertThat(props.containsKey("payment.bank-private")).isFalse();
        ChannelSignatureService signer = new PaymentCryptoConfig().channelSignatureService(
                props.getProperty("payment.merchant-private"),
                props.getProperty("payment.bank-public"),
                props.getProperty("payment.jd-key"));
        assertThat(signer.signRequest(ChannelSignatureService.CHANNEL_BANK_BIND, Map.of("amount", "10.00"))).isNotBlank();
        assertThatThrownBy(() -> signer.signResponse(ChannelSignatureService.CHANNEL_BANK_BIND, Map.of("amount", "10.00")))
                .isInstanceOf(IllegalStateException.class);
    }
}
