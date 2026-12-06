package com.insure.platform.engine.validate;

import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

@Component
public class RegexValidator implements FieldRuleValidator {
    private final Cache<String, Pattern> patterns = Caffeine.newBuilder().maximumSize(256).build();

    @Override public String ruleType() { return "REGEX"; }

    @Override
    public void validate(String fieldKey, Object value, Map<String, Object> params, String errorMsg) {
        if (!(params.get("pattern") instanceof String expression) || expression.isBlank()) {
            throw invalidConfig(fieldKey, "缺少字符串参数 pattern");
        }
        try {
            Pattern pattern = patterns.get(expression, Pattern::compile);
            if (!(value instanceof String text) || !pattern.matcher(text).matches()) {
                throw rejected(fieldKey, errorMsg);
            }
        } catch (PatternSyntaxException e) {
            throw invalidConfig(fieldKey, "正则表达式语法错误");
        }
    }
}
