package com.insure.platform.mock.persistence;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Repository
public class MockLedgerRepository {
    public record Trade(String payNo, String bizOrderNo, String channel, String tradeNo, BigDecimal amount, String agreementNo) {}
    public record Acceptance(Trade trade, boolean created) {}
    public record Receipt(String number, boolean approved) {}

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final RowMapper<Trade> TRADE = (rs, i) -> new Trade(
            rs.getString("pay_no"), rs.getString("biz_order_no"), rs.getString("channel_code"),
            rs.getString("trade_no"), rs.getBigDecimal("amount"), rs.getString("agreement_no"));

    private final JdbcTemplate jdbc;

    public MockLedgerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static String identifier(Object value, String name) {
        if (!(value instanceof String text) || !IDENTIFIER.matcher(text).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, name + " 格式错误");
        }
        return text;
    }

    private static String number(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }

    public Acceptance accept(String channel, String payNo, String bizOrderNo, BigDecimal amount, String agreementNo) {
        Trade trade = new Trade(payNo, bizOrderNo, channel, number("TXN"), amount, agreementNo);
        try {
            jdbc.update("INSERT INTO mock_gateway_trade(pay_no,biz_order_no,channel_code,trade_no,amount,agreement_no) VALUES(?,?,?,?,?,?)",
                    payNo, bizOrderNo, channel, trade.tradeNo(), amount, agreementNo);
            return new Acceptance(trade, true);
        } catch (DuplicateKeyException duplicate) {
            List<Trade> existing = jdbc.query("SELECT * FROM mock_gateway_trade WHERE pay_no=?", TRADE, payNo);
            if (!existing.isEmpty()) {
                Trade saved = existing.getFirst();
                if (saved.channel().equals(channel) && saved.bizOrderNo().equals(bizOrderNo)
                        && saved.amount().compareTo(amount) == 0 && Objects.equals(saved.agreementNo(), agreementNo)) {
                    return new Acceptance(saved, false);
                }
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "支付单号或业务订单号已关联其他支付参数");
        }
    }

    public Trade find(String payNo, String channel) {
        return jdbc.query("SELECT * FROM mock_gateway_trade WHERE pay_no=? AND channel_code=?", TRADE, payNo, channel)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "渠道流水不存在"));
    }

    public Receipt receipt(String operation, String order, boolean approved) {
        identifier(order, "X-Order-No");
        String receipt = number("POLICY".equals(operation) ? "POL" : "UW");
        try {
            jdbc.update("INSERT INTO mock_insurance_receipt(operation_type,order_no,receipt_no,approved) VALUES(?,?,?,?)",
                    operation, order, receipt, approved);
            return new Receipt(receipt, approved);
        } catch (DuplicateKeyException duplicate) {
            return jdbc.queryForObject("SELECT receipt_no,approved FROM mock_insurance_receipt WHERE operation_type=? AND order_no=?",
                    (rs, i) -> new Receipt(rs.getString(1), rs.getBoolean(2)), operation, order);
        }
    }
}
