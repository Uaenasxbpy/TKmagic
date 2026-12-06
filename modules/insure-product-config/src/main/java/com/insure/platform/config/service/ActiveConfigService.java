package com.insure.platform.config.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.common.web.TraceIdFilter;
import com.insure.platform.config.api.ActiveConfig;
import com.insure.platform.config.api.ConfigSource;
import com.insure.platform.config.cache.RedisConfigCache;
import com.insure.platform.config.persistence.ProductConfigMapper;
import com.insure.platform.config.persistence.ProductConfigRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/** 先查本地缓存和 Redis，未命中时读库。独立保存校验通过的配置，供读取异常时回退。 */
@Service
public class ActiveConfigService {
    private static final Logger log = LoggerFactory.getLogger(ActiveConfigService.class);
    private final Cache<String, ProductMetaConfig> l1 = Caffeine.newBuilder()
            .maximumSize(1000).expireAfterWrite(Duration.ofMinutes(10)).build();
    private final ConcurrentHashMap<String, ProductMetaConfig> lastValidSnapshot = new ConcurrentHashMap<>();
    private final Object[] locks = new Object[128];
    private final ProductConfigMapper mapper;
    private final RedisConfigCache redis;
    private final ObjectMapper json;
    private final ConfigSanitizer sanitizer;

    public ActiveConfigService(ProductConfigMapper mapper, RedisConfigCache redis, ObjectMapper json,
                               ConfigSanitizer sanitizer) {
        this.mapper = mapper;
        this.redis = redis;
        this.json = json;
        this.sanitizer = sanitizer;
        Arrays.setAll(locks, index -> new Object());
    }

    public ActiveConfig active(String code) {
        sanitizer.validateCode(code);
        ProductMetaConfig cached = l1.getIfPresent(code);
        if (cached != null) {
            return ActiveConfig.from(cached, ConfigSource.L1_CAFFEINE);
        }
        synchronized (lock(code)) {
            cached = l1.getIfPresent(code);
            return cached == null ? load(code) : ActiveConfig.from(cached, ConfigSource.L1_CAFFEINE);
        }
    }

    public void invalidate(String code) {
        synchronized (lock(code)) {
            l1.invalidate(code);
        }
    }

    private Object lock(String code) {
        return locks[Math.floorMod(code.hashCode(), locks.length)];
    }

    private ActiveConfig load(String code) {
        String ticket = null;
        try {
            String value = redis.get(code);
            if (RedisConfigCache.MISSING.equals(value)) {
                throw missing();
            }
            if (value != null) {
                return decode(code, null, value, ConfigSource.L2_REDIS);
            }
            ticket = redis.beginFill(code);
        } catch (DataAccessException e) {
            log.warn("Redis 读缓存暂不可用，查询数据库 productCode={} error={}", code, e.getClass().getSimpleName());
        }

        ProductConfigRow row;
        try {
            row = mapper.findActive(code);
        } catch (DataAccessException e) {
            return fallback(code, ConfigSource.DB, "数据库查询失败");
        }
        if (row == null) {
            writeCache(code, ticket, RedisConfigCache.MISSING, true);
            throw missing();
        }
        ActiveConfig result = decode(code, row.getVersion(), row.getConfigJson(), ConfigSource.DB);
        if (result.source() != ConfigSource.FALLBACK_SNAPSHOT) {
            writeCache(code, ticket, row.getConfigJson(), false);
        }
        return result;
    }

    private void writeCache(String code, String ticket, String value, boolean missing) {
        if (ticket != null) {
            try {
                redis.fill(code, ticket, value, missing);
            } catch (DataAccessException e) {
                log.warn("Redis 写缓存暂不可用 productCode={} error={}", code, e.getClass().getSimpleName());
            }
        }
    }

    private ActiveConfig decode(String code, Integer expectedVersion, String value, ConfigSource source) {
        ProductMetaConfig parsed;
        ProductMetaConfig prepared;
        try {
            parsed = json.readValue(value, ProductMetaConfig.class);
            prepared = sanitizer.prepare(parsed);
        } catch (BizException e) {
            return fallback(code, source, e.getMessage());
        } catch (JsonProcessingException | IllegalArgumentException e) {
            return fallback(code, source, "配置 JSON 无法解析");
        }
        if (!code.equals(prepared.productCode()) || prepared.version() == null || prepared.version() < 1
                || (expectedVersion != null && !expectedVersion.equals(prepared.version()))) {
            return fallback(code, source, "配置编码或版本与记录不一致");
        }
        lastValidSnapshot.put(code, prepared);
        l1.put(code, prepared);
        if (prepared != parsed) {
            log.warn("[CONFIG_DEGRADED] traceId={} productCode={} source={} 已填充可选字段默认值",
                    MDC.get(TraceIdFilter.MDC_KEY), code, source);
            return ActiveConfig.from(prepared, ConfigSource.FALLBACK_DEFAULT);
        }
        return ActiveConfig.from(prepared, source);
    }

    private ActiveConfig fallback(String code, ConfigSource source, String reason) {
        ProductMetaConfig snapshot = lastValidSnapshot.get(code);
        log.warn("[CONFIG_DEGRADED] traceId={} productCode={} source={} snapshotVersion={} reason={}",
                MDC.get(TraceIdFilter.MDC_KEY), code, source, snapshot == null ? null : snapshot.version(), reason);
        if (snapshot == null) {
            throw new BizException(ErrorCode.CONFIG_UNAVAILABLE, "当前配置不可用，且本节点尚无有效快照");
        }
        return ActiveConfig.from(snapshot, ConfigSource.FALLBACK_SNAPSHOT);
    }

    private BizException missing() {
        return new BizException(ErrorCode.PRODUCT_NOT_FOUND, "该产品没有已发布的配置");
    }
}
