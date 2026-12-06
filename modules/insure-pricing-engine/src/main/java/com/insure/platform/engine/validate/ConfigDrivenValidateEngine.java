package com.insure.platform.engine.validate;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.model.ProductMetaConfig.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

@Component
public class ConfigDrivenValidateEngine {
    private static final Logger log = LoggerFactory.getLogger(ConfigDrivenValidateEngine.class);
    private final Map<String, FieldRuleValidator> strategies;

    public ConfigDrivenValidateEngine(List<FieldRuleValidator> validators) {
        this.strategies = validators.stream().collect(Collectors.toUnmodifiableMap(FieldRuleValidator::ruleType, Function.identity()));
    }

    /** 配置中的顺序即校验顺序，错误提示沿用当前版本声明的文案。 */
    public void validate(InsureContext context) {
        List<Validator> rules = context.config().validators();
        if (rules == null) {
            return;
        }
        for (Validator rule : rules) {
            if (rule == null || rule.fieldKey() == null || rule.fieldKey().isBlank()) {
                throw new BizException(ErrorCode.ENGINE_CONFIG_ERROR, "validators 中缺少 fieldKey");
            }
            String type = rule.ruleType();
            FieldRuleValidator strategy = type == null ? null : strategies.get(type);
            if (strategy == null) {
                log.warn("[UNKNOWN_RULE_TYPE] traceId={} productCode={} ruleType={}",
                        MDC.get("traceId"), context.config().productCode(), type);
                throw new BizException(ErrorCode.ENGINE_CONFIG_ERROR, "未注册的校验规则 " + type);
            }
            Map<String, Object> params = rule.params() == null ? Map.of() : rule.params();
            strategy.validate(rule.fieldKey(), context.getFieldValue(rule.fieldKey()), params, rule.errorMsg());
            context.executedValidators().add(rule.fieldKey() + ":" + type);
        }
    }
}
