package com.insure.platform.bridge.order;

import com.insure.platform.common.InsureQuoteRequest;
import com.insure.platform.common.Terminal;

import java.math.BigDecimal;
import java.util.Map;

/** 完成端侧适配后的订单主干，客户端金额仅表示保额，实际保费由 FlexKernel 重算。 */
public record InsureOrderBO(String productCode, Terminal terminal, String userId, String insuredName,
                           String idCard, Integer insuredAge, String insuredGender, BigDecimal coverageAmount,
                           Boolean hasSocialSecurity, Map<String, Object> extFields) {
    public InsureQuoteRequest quoteRequest() {
        return new InsureQuoteRequest(productCode, terminal.name(), insuredAge, insuredGender, coverageAmount,
                hasSocialSecurity, idCard, extFields);
    }
}
