package com.insure.platform.payment.lock;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.lock.DistributedLock;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/** 通用分布式锁切面：先获取可续租锁再执行业务方法，确保事务提交完成后再释放锁。 */
@Aspect
@Component
public class DistributedLockAspect {
    private static final Logger log = LoggerFactory.getLogger(DistributedLockAspect.class);
    private final RedissonClient redis;

    public DistributedLockAspect(RedissonClient redis) {
        this.redis = redis;
    }

    @Around("@annotation(lockSpec)")
    public Object locked(ProceedingJoinPoint call, DistributedLock lockSpec) throws Throwable {
        RLock lock = redis.getLock(lockSpec.prefix() + call.getArgs()[0]);
        try {
            if (!lock.tryLock(lockSpec.waitSeconds(), TimeUnit.SECONDS)) {
                throw new BizException(ErrorCode.PAYMENT_CONFLICT, lockSpec.busyMessage());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "分布式锁等待被中断");
        } catch (RedisException e) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "分布式锁服务暂不可用");
        }
        try {
            return call.proceed();
        } finally {
            try {
                lock.unlock();
            } catch (RedisException | IllegalMonitorStateException e) {
                log.warn("分布式锁释放未确认 error={}", e.getClass().getSimpleName());
            }
        }
    }
}
