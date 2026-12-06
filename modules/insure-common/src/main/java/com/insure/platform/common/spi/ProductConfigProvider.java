package com.insure.platform.common.spi;

import com.insure.platform.common.model.ProductMetaConfig;

/** 引擎只需知道本次生效的配置及其来源，缓存和数据库的选择由配置中心负责。 */
public interface ProductConfigProvider {
    Loaded load(String productCode);

    record Loaded(ProductMetaConfig config, String source) {}
}
