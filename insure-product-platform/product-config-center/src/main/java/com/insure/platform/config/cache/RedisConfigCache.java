package com.insure.platform.config.cache;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/** 管理二级缓存的正值、短期空占位，以及跨节点失效广播。 */
@Component
public class RedisConfigCache {
    public static final String CHANNEL = "product:config:evict";
    public static final String MISSING = "__PRODUCT_NOT_FOUND__";
    private static final String ACTIVE_PREFIX = "product:config:active:";
    private static final String FILL_PREFIX = "product:config:fill:";

    // 查询数据库前领取短期回填凭据。发布时一并删除凭据，使旧查询不能回填过期配置或空值。
    private static final DefaultRedisScript<Long> FILL = new DefaultRedisScript<>("""
            if redis.call('get', KEYS[2]) == ARGV[1] then
                redis.call('set', KEYS[1], ARGV[2], 'EX', ARGV[3])
                redis.call('del', KEYS[2])
                return 1
            end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<Long> EVICT = new DefaultRedisScript<>("""
            redis.call('del', KEYS[1], KEYS[2])
            return redis.call('publish', ARGV[1], ARGV[2])
            """, Long.class);
    private final StringRedisTemplate template;

    public RedisConfigCache(StringRedisTemplate template) {
        this.template = template;
    }

    public String get(String code) {
        return template.opsForValue().get(ACTIVE_PREFIX + code);
    }

    public String beginFill(String code) {
        String ticket = UUID.randomUUID().toString();
        template.opsForValue().set(FILL_PREFIX + code, ticket, Duration.ofSeconds(15));
        return ticket;
    }

    public void fill(String code, String ticket, String value, boolean missing) {
        long ttlSeconds = missing ? 60 : 1800 + ThreadLocalRandom.current().nextInt(301);
        template.execute(FILL, List.of(ACTIVE_PREFIX + code, FILL_PREFIX + code),
                ticket, value, Long.toString(ttlSeconds));
    }

    public void evict(String code) {
        template.execute(EVICT, List.of(ACTIVE_PREFIX + code, FILL_PREFIX + code), CHANNEL, code);
    }
}
