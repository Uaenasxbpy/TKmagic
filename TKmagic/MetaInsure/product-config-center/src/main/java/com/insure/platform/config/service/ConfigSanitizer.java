package com.insure.platform.config.service;

import java.math.BigDecimal;
import java.util.List;

import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.ProductMetaConfig;
import com.insure.platform.common.ProductMetaConfig.RateConfig;
import com.insure.platform.common.ProductMetaConfig.UiField;
import org.springframework.stereotype.Component;

/** 发布和读取共享核心字段校验，读取时再补齐终端列表及默认费率。 */
@Component
public class ConfigSanitizer {
    private static final List<String> DEFAULT_TERMINALS = List.of("APP", "H5", "MINI");

    public void validate(ProductMetaConfig config) {
        if (config == null) {
            throw invalid("配置不能为空");
        }
        validateCode(config.productCode());
        if (config.productName() != null && config.productName().codePointCount(0, config.productName().length()) > 128) {
            throw invalid("productName 不能超过 128 个字符");
        }
        if (config.uiFields() == null || config.uiFields().isEmpty()) {
            throw invalid("uiFields 至少需要一个字段");
        }
        for (int i = 0; i < config.uiFields().size(); i++) {
            UiField field = config.uiFields().get(i);
            if (field == null || field.fieldKey() == null || field.fieldKey().isBlank()) {
                throw invalid("uiFields[" + i + "].fieldKey 不能为空");
            }
        }
        if (config.rateConfig() == null || config.rateConfig().formula() == null || config.rateConfig().formula().isBlank()) {
            throw invalid("rateConfig.formula 不能为空");
        }
    }

    public void validateCode(String code) {
        if (code == null || code.isBlank() || code.codePointCount(0, code.length()) > 64
                || !code.equals(code.strip()) || code.contains("/") || code.codePoints().anyMatch(Character::isISOControl)) {
            throw invalid("productCode 必须为 1 至 64 个字符，且不能包含首尾空白、斜线或控制字符");
        }
    }

    // 无需补值时返回原对象，读取流程据此区分正常命中和字段级降级。
    public ProductMetaConfig prepare(ProductMetaConfig config) {
        validate(config);
        List<UiField> fields = config.uiFields();
        boolean needsTerminals = fields.stream().anyMatch(field -> field.terminals() == null);
        RateConfig rates = config.rateConfig();
        if (!needsTerminals && rates.defaultRate() != null) {
            return config;
        }
        if (needsTerminals) {
            fields = fields.stream().map(field -> field.terminals() != null ? field
                    : new UiField(field.fieldKey(), field.label(), field.componentType(), field.required(), DEFAULT_TERMINALS, field.options()))
                    .toList();
        }
        if (rates.defaultRate() == null) {
            rates = new RateConfig(rates.baseFactorTable(), rates.formula(), BigDecimal.ZERO);
        }
        return new ProductMetaConfig(config.productCode(), config.productName(), config.version(), fields,
                config.validators(), rates, config.downstreamMapping(), config.customExtHooks());
    }

    private BizException invalid(String reason) {
        return new BizException(ErrorCode.INVALID_CONFIG, reason);
    }
}
