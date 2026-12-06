package com.insure.platform.engine.validate;

import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class RequiredValidator implements FieldRuleValidator {
    @Override public String ruleType() { return "REQUIRED"; }

    @Override
    public void validate(String fieldKey, Object value, Map<String, Object> params, String errorMsg) {
        if (value == null || value instanceof String text && text.isBlank()) {
            throw rejected(fieldKey, errorMsg);
        }
    }
}
