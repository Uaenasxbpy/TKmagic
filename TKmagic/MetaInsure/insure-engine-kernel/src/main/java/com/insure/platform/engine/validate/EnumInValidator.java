package com.insure.platform.engine.validate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;

@Component
public class EnumInValidator implements FieldRuleValidator {
    @Override public String ruleType() { return "ENUM_IN"; }

    @Override
    public void validate(String fieldKey, Object value, Map<String, Object> params, String errorMsg) {
        if (!(params.get("allowed") instanceof List<?> allowed) || allowed.isEmpty()) {
            throw invalidConfig(fieldKey, "allowed 必须为非空数组");
        }
        if (value == null || allowed.stream().noneMatch(item -> equivalent(item, value))) {
            throw rejected(fieldKey, errorMsg);
        }
    }

    // JSON 金额可能解码为不同的 Java 数值类型，按数值比较仍可正确识别同一档位。
    private boolean equivalent(Object item, Object value) {
        if (item instanceof Number left && value instanceof Number right) {
            return new BigDecimal(left.toString()).compareTo(new BigDecimal(right.toString())) == 0;
        }
        return Objects.equals(item, value);
    }
}
