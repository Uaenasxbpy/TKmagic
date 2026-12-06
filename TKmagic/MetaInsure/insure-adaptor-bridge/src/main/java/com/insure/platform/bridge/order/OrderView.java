package com.insure.platform.bridge.order;

import java.math.BigDecimal;
import com.insure.platform.common.OrderStatus;
import com.insure.platform.common.PayStatus;

/** 支付单尚未创建时 payStatus 为空；查询不暴露被保险人的证件原文。 */
public record OrderView(String orderNo, String productCode, int configVersion, String terminal, String userId,
                        BigDecimal premium, OrderStatus orderStatus, String underwriteNo, String policyNo, PayStatus payStatus) {}
