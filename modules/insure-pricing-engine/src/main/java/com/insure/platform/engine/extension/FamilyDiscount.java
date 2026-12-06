package com.insure.platform.engine.extension;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.spi.ProductExt;
import com.insure.platform.common.spi.RateAdjustExtPoint;
import org.springframework.stereotype.Component;

@Component
@ProductExt(extCode = "FAMILY_DISCOUNT_EXT")
public class FamilyDiscount implements RateAdjustExtPoint {
    private static final BigDecimal MULTIPLIER = new BigDecimal("0.90");

    @Override
    public void apply(InsureContext context) {
        if (context.getFieldValue("familyCount") == null || ExtensionFields.positiveInteger(context, "familyCount") < 2) {
            return;
        }
        BigDecimal before = context.finalPremium();
        BigDecimal after = before.multiply(MULTIPLIER).setScale(2, RoundingMode.HALF_UP);
        context.setFinalPremium(after);
        context.discounts().add(new InsureContext.Discount("FAMILY_DISCOUNT_EXT", MULTIPLIER, before.subtract(after)));
    }
}
