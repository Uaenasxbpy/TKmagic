package com.insure.platform.order.api;

import com.insure.platform.common.model.OrderStatus;
import com.insure.platform.common.model.PayStatus;

import java.math.BigDecimal;

/** 支付单尚未创建时 payStatus 为空；查询不暴露被保险人的证件原文。 */
public record OrderView(String orderNo, String productCode, int configVersion, String terminal, String userId,
                        BigDecimal premium, OrderStatus orderStatus, String underwriteNo, String policyNo, PayStatus payStatus) {
    public OrderView withPayStatus(PayStatus status) {
        return new OrderView(orderNo, productCode, configVersion, terminal, userId,
                premium, orderStatus, underwriteNo, policyNo, status);
    }
}
