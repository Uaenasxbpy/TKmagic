package com.insure.platform.engine.extension;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.spi.ProductExt;
import com.insure.platform.common.spi.ValidateExtPoint;
import org.springframework.stereotype.Component;

@Component
@ProductExt(extCode = "HIGH_RISK_JOB_CHECK")
public class HighRiskJobCheck implements ValidateExtPoint {
    @Override
    public void apply(InsureContext context) {
        int occupation = ExtensionFields.positiveInteger(context, "occupationClass");
        if (occupation >= 5) {
            throw new BizException(ErrorCode.UNDERWRITING_DECLINED, "HIGH_RISK_JOB_CHECK：5 类及以上高危职业不在承保范围");
        }
    }
}
