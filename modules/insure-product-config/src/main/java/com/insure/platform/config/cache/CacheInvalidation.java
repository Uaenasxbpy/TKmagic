package com.insure.platform.config.cache;

import com.insure.platform.config.service.ActiveConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 数据库提交后才清缓存，避免事务回滚时误发通知。Redis 暂不可用时在本节点排队重试。 */
@Component
public class CacheInvalidation {
    private static final Logger log = LoggerFactory.getLogger(CacheInvalidation.class);
    private final ActiveConfigService active;
    private final RedisConfigCache redis;
    private final Set<String> pending = ConcurrentHashMap.newKeySet();

    public CacheInvalidation(ActiveConfigService active, RedisConfigCache redis) {
        this.active = active;
        this.redis = redis;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCommit(ProductConfigChanged event) {
        String code = event.productCode();
        // 先删除 Redis 中的旧值，再清 L1，避免新请求用过期的 L2 数据重新填充 L1。
        try {
            evictRedis(code);
        } finally {
            active.invalidate(code);
        }
    }

    @Scheduled(fixedDelay = 5000)
    public void retryPending() {
        for (String code : pending) {
            if (pending.remove(code) && !evictRedis(code)) {
                break;
            }
        }
    }

    private boolean evictRedis(String code) {
        try {
            redis.evict(code);
            return true;
        } catch (DataAccessException e) {
            pending.add(code);
            log.warn("Redis 失效广播待重试 productCode={} error={}", code, e.getClass().getSimpleName());
            return false;
        }
    }
}
