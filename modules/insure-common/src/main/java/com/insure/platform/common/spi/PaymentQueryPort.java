package com.insure.platform.common.spi;

import com.insure.platform.common.model.PayStatus;

import java.util.Optional;

/** 支付域向订单域暴露的只读查询契约，避免订单模块跨表 JOIN t_payment_order。 */
public interface PaymentQueryPort {
    Optional<PayStatus> findPayStatus(String bizOrderNo);
}
