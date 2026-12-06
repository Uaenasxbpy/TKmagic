package com.insure.platform.bridge.order;

import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.OrderStatus;
import com.insure.platform.common.PayStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Repository
public class OrderRepository {
    public record Work(String orderNo, OrderStatus state, String snapshot, String underwriteNo) {}
    private final JdbcTemplate jdbc;

    public OrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void register(String no, InsureOrderBO input, int version, BigDecimal premium, String extJson, String snapshot) {
        jdbc.update("""
                INSERT INTO t_insure_order(order_no, product_code, config_version, terminal, user_id, insured_name,
                    insured_id_card, insured_age, coverage_amount, premium, ext_fields_json, request_snapshot_json, order_status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'INIT')
                """, no, input.productCode(), version, input.terminal().name(), input.userId(), input.insuredName(),
                input.idCard(), input.insuredAge(), input.coverageAmount(), premium, extJson, snapshot);
        // 在首次提交事务中预留核保租约，扫表线程不会抢走正常请求中的同步核保。
        jdbc.update("""
                UPDATE t_insure_order SET order_status='UNDERWRITING',
                    bridge_retry_at=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 20 SECOND)
                WHERE order_no=? AND order_status='INIT'
                """, no);
    }

    public OrderView get(String orderNo) {
        return jdbc.query("""
                SELECT o.order_no,o.product_code,o.config_version,o.terminal,o.user_id,o.premium,o.order_status,
                    o.underwrite_no,o.policy_no,p.pay_status
                FROM t_insure_order o LEFT JOIN t_payment_order p ON p.biz_order_no=o.order_no WHERE o.order_no=?
                """, (rs, i) -> new OrderView(rs.getString("order_no"), rs.getString("product_code"),
                rs.getInt("config_version"), rs.getString("terminal"), rs.getString("user_id"), rs.getBigDecimal("premium"),
                OrderStatus.valueOf(rs.getString("order_status")), rs.getString("underwrite_no"), rs.getString("policy_no"),
                rs.getString("pay_status") == null ? null : PayStatus.valueOf(rs.getString("pay_status"))), orderNo)
                .stream().findFirst().orElseThrow(() -> new BizException(ErrorCode.ORDER_NOT_FOUND, "投保单不存在"));
    }

    public List<String> pending() {
        return jdbc.queryForList("""
                SELECT order_no FROM t_insure_order WHERE order_status IN ('UNDERWRITING','PAID')
                AND (bridge_retry_at IS NULL OR bridge_retry_at<=CURRENT_TIMESTAMP(3))
                ORDER BY bridge_retry_at,id LIMIT 32
                """, String.class);
    }

    /** CAS 只占用短租约。远程 I/O 在事务外执行，持有者退出后由其他实例重新领取。 */
    public Work claim(String no) {
        int count = jdbc.update("""
                UPDATE t_insure_order SET bridge_retry_at=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 20 SECOND)
                WHERE order_no=? AND order_status IN ('UNDERWRITING','PAID')
                  AND (bridge_retry_at IS NULL OR bridge_retry_at<=CURRENT_TIMESTAMP(3))
                """, no);
        if (count == 0) return null;
        return jdbc.queryForObject("""
                SELECT order_no,order_status,request_snapshot_json,underwrite_no FROM t_insure_order WHERE order_no=?
                """, (rs, i) -> new Work(rs.getString(1), OrderStatus.valueOf(rs.getString(2)), rs.getString(3),
                rs.getString(4)), no);
    }

    public void underwritten(String no, boolean approved, String underwriteNo) {
        jdbc.update("""
                UPDATE t_insure_order SET order_status=?,underwrite_no=?,bridge_retry_at=NULL
                WHERE order_no=? AND order_status='UNDERWRITING'
                """, approved ? "WAIT_PAY" : "UNDERWRITE_REJECTED", underwriteNo, no);
    }

    public void issued(String no, String policyNo) {
        jdbc.update("""
                UPDATE t_insure_order SET order_status='ISSUED',policy_no=?,bridge_retry_at=NULL
                WHERE order_no=? AND order_status='PAID'
                """, policyNo, no);
    }
}
