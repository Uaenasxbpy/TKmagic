package com.insure.platform.common.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 发布接口和运行时读取共用同一配置模型，各层均允许携带后续阶段新增的字段。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProductMetaConfig(
        String productCode,
        String productName,
        Integer version,
        List<UiField> uiFields,
        List<Validator> validators,
        RateConfig rateConfig,
        Map<String, Map<String, String>> downstreamMapping,
        List<String> customExtHooks) {

    /** 由服务端分配版本号，保证配置正文和数据库记录版本一致。 */
    public ProductMetaConfig withVersion(int assignedVersion) {
        return new ProductMetaConfig(productCode, productName, assignedVersion, uiFields,
                validators, rateConfig, downstreamMapping, customExtHooks);
    }

    public enum ComponentType {
        INPUT, SELECT, DATE, NUMBER
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UiField(
            String fieldKey,
            String label,
            ComponentType componentType,
            Boolean required,
            List<String> terminals,
            List<FieldOption> options) {
        public UiField(String fieldKey, String label, ComponentType componentType, Boolean required, List<String> terminals) {
            this(fieldKey, label, componentType, required, terminals, null);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FieldOption(Object value, String label) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Validator(
            String fieldKey,
            String ruleType,
            Map<String, Object> params,
            String errorMsg) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RateConfig(
            Map<String, Object> baseFactorTable,
            String formula,
            BigDecimal defaultRate) {}
}
