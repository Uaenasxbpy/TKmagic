package com.insure.platform.common.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 每次请求独享一份上下文，通用校验、费率计算和特品钩子在同一配置版本上顺序工作。 */
public final class InsureContext {
    private final ProductMetaConfig config;
    private final InsureQuoteRequest request;
    private final List<String> executedValidators = new ArrayList<>();
    private final List<String> appliedHooks = new ArrayList<>();
    private final List<Discount> discounts = new ArrayList<>();
    private BigDecimal baseRate;
    private BigDecimal rawPremium;
    private BigDecimal finalPremium;
    private boolean rateDegraded;

    public InsureContext(ProductMetaConfig config, InsureQuoteRequest request) {
        this.config = config;
        this.request = request;
    }

    // 即使主干字段为空，也不能用扩展字段中的同名值绕过校验。
    public Object getFieldValue(String key) {
        return switch (key) {
            case "productCode" -> request.productCode();
            case "terminal" -> request.terminal();
            case "insuredAge" -> request.insuredAge();
            case "insuredGender" -> request.insuredGender();
            case "coverageAmount" -> request.coverageAmount();
            case "hasSocialSecurity" -> request.hasSocialSecurity();
            case "idCard" -> request.idCard();
            default -> request.extFields() == null ? null : request.extFields().get(key);
        };
    }

    public ProductMetaConfig config() { return config; }
    public InsureQuoteRequest request() { return request; }
    public BigDecimal baseRate() { return baseRate; }
    public void setBaseRate(BigDecimal value) { baseRate = value; }
    public BigDecimal rawPremium() { return rawPremium; }
    public void setRawPremium(BigDecimal value) { rawPremium = value; }
    public BigDecimal finalPremium() { return finalPremium; }
    public void setFinalPremium(BigDecimal value) { finalPremium = value; }
    public boolean rateDegraded() { return rateDegraded; }
    public void setRateDegraded(boolean value) { rateDegraded = value; }
    public List<String> executedValidators() { return executedValidators; }
    public List<String> appliedHooks() { return appliedHooks; }
    public List<Discount> discounts() { return discounts; }

    /** amount 表示本次优惠减免的金额，multiplier 表示折扣系数。 */
    public record Discount(String hook, BigDecimal multiplier, BigDecimal amount) {}
}
