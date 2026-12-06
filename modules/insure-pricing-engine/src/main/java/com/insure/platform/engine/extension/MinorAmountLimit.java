package com.insure.platform.engine.extension;

import java.math.BigDecimal;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.spi.ProductExt;
import com.insure.platform.common.spi.ValidateExtPoint;
import org.springframework.stereotype.Component;

@Component
@ProductExt(extCode = "MINOR_AMOUNT_LIMIT")
public class MinorAmountLimit implements ValidateExtPoint {
    private static final BigDecimal CHILD_LIMIT = new BigDecimal("200000");
    private static final BigDecimal TEEN_LIMIT = new BigDecimal("500000");

    @Override
    public void apply(InsureContext context) {
        Integer age = context.request().insuredAge();
        BigDecimal amount = context.request().coverageAmount();
        if (age == null || age < 0 || amount == null || amount.signum() <= 0) {
            throw new BizException(ErrorCode.VALIDATION_FAILED, "核验未成年人身故保额需要有效年龄和正数保额");
        }
        if (age < 10 && amount.compareTo(CHILD_LIMIT) > 0) {
            throw new BizException(ErrorCode.UNDERWRITING_DECLINED, "MINOR_AMOUNT_LIMIT：10 周岁以下身故保额不得超过 20 万元");
        }
        if (age < 18 && amount.compareTo(TEEN_LIMIT) > 0) {
            throw new BizException(ErrorCode.UNDERWRITING_DECLINED, "MINOR_AMOUNT_LIMIT：10 至 17 周岁身故保额不得超过 50 万元");
        }
    }
}
