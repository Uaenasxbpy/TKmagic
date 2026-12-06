package com.insure.platform.payment.persistence;

import com.insure.platform.common.web.TraceIdFilter;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;

/** 先用单独事务保存原始回调，再验证并更新处理结果，失败回调同样留下证据。 */
@Repository
public class CallbackAuditRepository {
    public static final int MAX_BODY_CHARS = 16000;
    private final JdbcTemplate jdbc;

    public CallbackAuditRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long begin(String channel, String body) {
        var keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO t_pay_callback_log(channel_code,raw_body,verify_status,handle_status,trace_id)
                    VALUES(?,?,'FAIL','ERROR',?)
                    """, new String[]{"id"});
            statement.setString(1, channel.length() > 24 ? "UNKNOWN" : channel);
            statement.setString(2, body.length() > MAX_BODY_CHARS ? body.substring(0, MAX_BODY_CHARS) : body);
            statement.setString(3, MDC.get(TraceIdFilter.MDC_KEY));
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void verified(long id, Object payNo, Object tradeNo, boolean valid) {
        jdbc.update("UPDATE t_pay_callback_log SET pay_no=?,channel_trade_no=?,verify_status=? WHERE id=?",
                auditIdentifier(payNo, 64), auditIdentifier(tradeNo, 96), valid ? "PASS" : "FAIL", id);
    }

    private String auditIdentifier(Object value, int size) {
        return value instanceof String s && s.length() <= size ? s : null;
    }
}
