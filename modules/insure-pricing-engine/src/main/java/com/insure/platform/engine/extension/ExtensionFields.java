package com.insure.platform.engine.extension;

import java.math.BigDecimal;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;

/** 扩展字段来自 JSON Map，职业类别、家庭人数须能无损转换为正整数。 */
final class ExtensionFields {
    private ExtensionFields() {}

    static int positiveInteger(InsureContext context, String key) {
        Object value = context.getFieldValue(key);
        if (value instanceof Number || value instanceof String) {
            try {
                int number = new BigDecimal(value.toString()).intValueExact();
                if (number > 0) {
                    return number;
                }
            } catch (NumberFormatException | ArithmeticException ignored) {
                // 统一返回字段错误，便于表单定位问题。
            }
        }
        throw new BizException(ErrorCode.VALIDATION_FAILED, key + " 必须为正整数");
    }
}
