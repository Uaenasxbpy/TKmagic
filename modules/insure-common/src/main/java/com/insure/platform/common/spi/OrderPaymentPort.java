package com.insure.platform.common.spi;

import com.insure.platform.common.model.OrderStatus;

import java.math.BigDecimal;

/** 订单域向支付域暴露的边界契约，避免支付模块直接读写 t_insure_order 表。 */
public interface OrderPaymentPort {

    /** 在当前事务内锁定待支付订单并返回归属用户、核定保费及订单状态。 */
    PayableOrder lockForPayment(String orderNo);

    /** 在当前事务内将 WAIT_PAY 订单推进至 PAID（支付成功）或 CLOSED（支付终态失败/关闭）。 */
    boolean markPaymentOutcome(String orderNo, boolean paid);

    record PayableOrder(String orderNo, String userId, BigDecimal premium, OrderStatus status) {}
}
