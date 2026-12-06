package com.insure.platform.common.spi;

import com.insure.platform.common.model.InsureContext;

public interface RateAdjustExtPoint {
    void apply(InsureContext context);
}
