package com.insure.platform.config.api;

public enum ConfigSource {
    L1_CAFFEINE,
    L2_REDIS,
    DB,
    FALLBACK_SNAPSHOT,
    FALLBACK_DEFAULT
}
