package com.insure.platform.common.model;

import java.math.BigDecimal;
import java.util.Map;

/** 主干字段参与公共流程，职业类别、家庭人数等产品差异放在 extFields。 */
public record InsureQuoteRequest(String productCode, String terminal, Integer insuredAge, String insuredGender,
                                 BigDecimal coverageAmount, Boolean hasSocialSecurity, String idCard,
                                 Map<String, Object> extFields) {}
