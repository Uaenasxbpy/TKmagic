package com.insure.platform.common.spi;

import com.insure.platform.common.model.InsureContext;
import com.insure.platform.common.model.ProductMetaConfig;

import java.util.List;

/** 只修改本次表单的字段副本，多个请求共用的缓存配置保持可复用。 */
public interface UiFieldExtPoint {
    void apply(InsureContext context, List<ProductMetaConfig.UiField> fields);
}
