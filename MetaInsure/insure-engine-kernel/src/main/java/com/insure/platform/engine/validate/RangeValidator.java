package com.insure.platform.engine.validate;

import java.math.BigDecimal;
import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class RangeValidator implements FieldRuleValidator {
    @Override public String ruleType() { return "RANGE"; }

    @Override
    public void validate(String fieldKey, Object value, Map<String, Object> params, String errorMsg) {
        BigDecimal min = bound(fieldKey, params, "min");
        BigDecimal max = bound(fieldKey, params, "max");
        if ((min == null && max == null) || (min != null && max != null && min.compareTo(max) > 0)) {
            throw invalidConfig(fieldKey, "需要有效的 min 或 max 边界");
        }
        try {
            BigDecimal number = decimal(value);
            if ((min != null && number.compareTo(min) < 0) || (max != null && number.compareTo(max) > 0)) {
                throw rejected(fieldKey, errorMsg);
            }
        } catch (NumberFormatException e) {
            throw rejected(fieldKey, errorMsg);
        }
    }

    private BigDecimal bound(String fieldKey, Map<String, Object> params, String key) {
        try {
            return params.containsKey(key) ? decimal(params.get(key)) : null;
        } catch (NumberFormatException e) {
            throw invalidConfig(fieldKey, key + " 必须是数值");
        }
    }

    private BigDecimal decimal(Object value) {
        if (value instanceof Number || value instanceof String) {
            return new BigDecimal(value.toString());
        }
        throw new NumberFormatException();
    }
}
