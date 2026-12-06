package com.insure.platform.payment.recovery;

import jakarta.annotation.PreDestroy;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RDelayedQueue;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/** Redisson 负责把到期支付单号移入就绪队列；数据库中的 PAYING 是队列丢失时的补偿依据。 */
@Component
public class RecheckQueue {
    private static final Logger log = LoggerFactory.getLogger(RecheckQueue.class);
    private final RBlockingQueue<String> ready;
    private final RDelayedQueue<String> delayed;

    public RecheckQueue(RedissonClient redis) {
        ready = redis.getBlockingQueue("payment:recheck:ready", StringCodec.INSTANCE);
        delayed = redis.getDelayedQueue(ready);
    }

    public void schedule(String payNo) {
        try {
            delayed.offer(payNo, 5, TimeUnit.SECONDS);
        } catch (RuntimeException unavailable) {
            log.warn("延时任务未确认，待扫表补偿 payNo={} error={}", payNo, unavailable.getClass().getSimpleName());
        }
    }

    public String poll() {
        return ready.poll();
    }

    @PreDestroy
    public void shutdown() {
        delayed.destroy();
    }
}
