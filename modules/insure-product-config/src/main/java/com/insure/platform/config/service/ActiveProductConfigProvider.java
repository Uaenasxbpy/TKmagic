package com.insure.platform.config.service;

import com.insure.platform.common.spi.ProductConfigProvider;
import org.springframework.stereotype.Component;

/** 直接复用生效读取链路，让引擎与配置管理看到同一个版本和缓存来源。 */
@Component
public class ActiveProductConfigProvider implements ProductConfigProvider {
    private final ActiveConfigService active;

    public ActiveProductConfigProvider(ActiveConfigService active) {
        this.active = active;
    }

    @Override
    public Loaded load(String productCode) {
        var result = active.active(productCode);
        return new Loaded(result.config(), result.source().name());
    }
}
