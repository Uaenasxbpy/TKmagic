package com.insure.platform.engine.validate;

import java.util.Map;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;

/** 单个规则只校验一个字段；注册、执行顺序和轨迹统一由引擎处理。 */
public interface FieldRuleValidator {
    String ruleType();

    void validate(String fieldKey, Object value, Map<String, Object> params, String errorMsg);

    default BizException rejected(String fieldKey, String errorMsg) {
        String message = errorMsg == null || errorMsg.isBlank() ? fieldKey + " 未通过 " + ruleType() + " 校验" : errorMsg;
        return new BizException(ErrorCode.VALIDATION_FAILED, message);
    }

    default BizException invalidConfig(String fieldKey, String detail) {
        return new BizException(ErrorCode.ENGINE_CONFIG_ERROR, fieldKey + " 的 " + ruleType() + " 规则配置无效，" + detail);
    }
}
