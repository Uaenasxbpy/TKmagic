package com.insure.platform.common.spi;

import com.insure.platform.common.model.InsureContext;

public interface ValidateExtPoint {
    void apply(InsureContext context);
}
