package com.insure.platform.config.api;

import com.insure.platform.common.model.ProductMetaConfig;

public record ActiveConfig(String productCode, int version, ConfigSource source, ProductMetaConfig config) {
    public static ActiveConfig from(ProductMetaConfig config, ConfigSource source) {
        return new ActiveConfig(config.productCode(), config.version(), source, config);
    }
}
