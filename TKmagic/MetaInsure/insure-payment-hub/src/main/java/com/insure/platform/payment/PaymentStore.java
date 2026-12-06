package com.insure.platform.payment;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.OrderStatus;
import com.insure.platform.common.PayStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.insure.platform.payment.PaymentData.*;

@Repository
public class PaymentStore {
    private static final String COLUMNS = "pay_no,biz_order_no,channel_code,agreement_no,amount,pay_status,channel_trade_no";
    private static final RowMapper<Row> PAYMENT = (rs, n) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3),
            rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getString(7));
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public PaymentStore(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
    }

    public Agreement bind(String user, String bank, String cardNo) {
        identifier(user, 64, "userId");
        identifier(bank, 32, "bankCode");
        if (cardNo == null || !cardNo.matches("[0-9]{12,19}")) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "cardNo 须为 12 到 19 位数字");
        }
        String masked = cardNo.substring(0, 6) + "*".repeat(cardNo.length() - 10) + cardNo.substring(cardNo.length() - 4);
        String agreement = newId("AGR_");
        jdbc.update("INSERT INTO t_user_bank_card(user_id,bank_code,card_no_mask,agreement_no,bind_status) VALUES(?,?,?,?,'ACTIVE')",
                user, bank, masked, agreement);
        return new Agreement(agreement, masked);
    }

    public Opened open(String bizNo, String channel, String agreement) {
        return tx.execute(status -> {
            // 锁住主单，先确认状态与归属，再按后端重算保费开立流水。事务提交后才允许联网。
            Order order = jdbc.query("SELECT user_id,premium,order_status FROM t_insure_order WHERE order_no=? FOR UPDATE",
                    (rs, n) -> new Order(rs.getString(1), rs.getBigDecimal(2), rs.getString(3)), bizNo)
                    .stream().findFirst().orElseThrow(() -> new BizException(ErrorCode.ORDER_NOT_FOUND, "投保单不存在"));
            Optional<Row> existing = byBusiness(bizNo);
            if (existing.isPresent()) {
                Row row = existing.get();
                checkTerms(row, channel, agreement);
                if (!row.payStatus().equals("INIT")) {
                    return new Opened(row, false);
                }
            }
            if (!OrderStatus.WAIT_PAY.name().equals(order.status()) || order.premium() == null || order.premium().signum() <= 0) {
                throw conflict("当前订单状态或保费不支持支付");
            }
            if (agreement != null) {
                Integer count = jdbc.queryForObject("""
                        SELECT COUNT(*) FROM t_user_bank_card
                        WHERE agreement_no=? AND user_id=? AND bind_status='ACTIVE'
                        """, Integer.class, agreement, order.userId());
                if (count == null || count != 1) {
                    throw conflict("签约协议无效或不属于该订单用户");
                }
            }
            String payNo = existing.map(Row::payNo).orElseGet(() -> newId("PAY_"));
            if (existing.isEmpty()) {
                jdbc.update("""
                        INSERT INTO t_payment_order(pay_no,biz_order_no,channel_code,agreement_no,amount,pay_status)
                        VALUES(?,?,?,?,?,'INIT')
                        """, payNo, bizNo, channel, agreement, order.premium());
            }
            int changed = jdbc.update("UPDATE t_payment_order SET pay_status='PAYING' WHERE pay_no=? AND pay_status='INIT'", payNo);
            if (changed != 1) {
                throw conflict("支付流水状态已变更");
            }
            return new Opened(required(payNo), true);
        });
    }

    void checkTerms(Row row, String channel, String agreement) {
        if (!row.channelCode().equals(channel) || !Objects.equals(row.agreementNo(), agreement)) {
            throw conflict("该订单已有不同渠道或协议的支付流水");
        }
    }

    /** 支付 CAS、主单推进和成功审计同事务提交。返回值指示提交后是否需要发出承保通知。 */
    public boolean settle(String channel, Notice notice, Long auditId) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Row row = jdbc.query("SELECT " + COLUMNS + " FROM t_payment_order WHERE pay_no=? FOR UPDATE", PAYMENT,
                    notice.payNo()).stream().findFirst().orElseThrow(this::notFound);
            if (!row.channelCode().equals(channel) || row.amount().compareTo(notice.amount()) != 0) {
                throw conflict("渠道或回调金额与原支付流水不一致");
            }
            PayStatus targetStatus = PayStatus.valueOf(notice.status());
            PayStatus current = PayStatus.valueOf(row.payStatus());
            if (!current.canTransitionTo(targetStatus)) {
                if (!row.payStatus().equals(notice.status()) || !Objects.equals(row.channelTradeNo(), notice.channelTradeNo())) {
                    throw conflict("支付终态或渠道流水号冲突");
                }
                audit(auditId, "DUPLICATE");
                return false;
            }
            boolean success = targetStatus == PayStatus.SUCCESS;
            int changed;
            if (success) {
                changed = jdbc.update("""
                        UPDATE t_payment_order SET pay_status='SUCCESS',channel_trade_no=?,paid_at=CURRENT_TIMESTAMP
                        WHERE pay_no=? AND pay_status='PAYING'
                        """, notice.channelTradeNo(), notice.payNo());
            } else {
                if (!List.of("FAILED", "CLOSED").contains(notice.status())) {
                    throw conflict("未知支付终态");
                }
                changed = jdbc.update("""
                        UPDATE t_payment_order SET pay_status=?,channel_trade_no=?,fail_reason=?
                        WHERE pay_no=? AND pay_status='PAYING'
                        """, notice.status(), notice.channelTradeNo(), "渠道确认 " + notice.status(), notice.payNo());
            }
            if (changed != 1) {
                throw conflict("支付流水状态已变更");
            }
            String target = success ? OrderStatus.PAID.name() : OrderStatus.CLOSED.name();
            if (jdbc.update("UPDATE t_insure_order SET order_status=? WHERE order_no=? AND order_status='WAIT_PAY'",
                    target, row.bizOrderNo()) != 1) {
                throw conflict("投保主单状态不允许本次支付推进");
            }
            audit(auditId, "SUCCESS");
            return success;
        }));
    }

    private void audit(Long id, String result) {
        if (id != null) {
            jdbc.update("UPDATE t_pay_callback_log SET handle_status=? WHERE id=?", result, id);
        }
    }

    public Optional<Row> byBusiness(String bizNo) {
        return jdbc.query("SELECT " + COLUMNS + " FROM t_payment_order WHERE biz_order_no=?", PAYMENT, bizNo).stream().findFirst();
    }

    public Optional<Row> byTrade(String tradeNo) {
        return jdbc.query("SELECT " + COLUMNS + " FROM t_payment_order WHERE channel_trade_no=?", PAYMENT, tradeNo).stream().findFirst();
    }

    public Row required(String payNo) {
        return jdbc.query("SELECT " + COLUMNS + " FROM t_payment_order WHERE pay_no=?", PAYMENT, payNo)
                .stream().findFirst().orElseThrow(this::notFound);
    }

    public View view(String bizNo) {
        Row row = byBusiness(bizNo).orElseThrow(this::notFound);
        List<Audit> logs = jdbc.query("""
                SELECT verify_status,handle_status,channel_trade_no,trace_id,created_at
                FROM t_pay_callback_log WHERE pay_no=? ORDER BY id
                """, (rs,n) -> new Audit(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getTimestamp(5).toLocalDateTime()), row.payNo());
        return new View(row.payNo(), bizNo, row.channelCode(), row.payStatus(), row.amount(), row.channelTradeNo(), logs);
    }

    // 每次补偿都会更新访问时间，未能恢复的一批订单不会长期挡住后面的流水。
    public List<String> overdue(java.sql.Timestamp cutoff) {
        return jdbc.queryForList("""
                SELECT pay_no FROM t_payment_order WHERE pay_status='PAYING' AND updated_at <= ?
                ORDER BY updated_at,id LIMIT 64
                """, String.class, cutoff);
    }

    public void touch(String payNo) {
        jdbc.update("UPDATE t_payment_order SET updated_at=CURRENT_TIMESTAMP WHERE pay_no=? AND pay_status='PAYING'", payNo);
    }

    private BizException notFound() {
        return new BizException(ErrorCode.PAYMENT_NOT_FOUND, "支付流水不存在");
    }
}
