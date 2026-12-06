package com.insure.platform.payment;

import java.util.concurrent.TimeUnit;

import com.insure.platform.common.BizException;
import com.insure.platform.common.DistributedLock;
import com.insure.platform.common.ErrorCode;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class PayLockAspect {
    private static final Logger log = LoggerFactory.getLogger(PayLockAspect.class);
    private final RedissonClient redis;

    public PayLockAspect(RedissonClient redis) { this.redis = redis; }

    // 先获得可续租的锁，再让流水仓储开启数据库事务。返回时事务已提交，锁才释放。
    @Around("@annotation(lockSpec)")
    public Object locked(ProceedingJoinPoint call, DistributedLock lockSpec) throws Throwable {
        RLock lock = redis.getLock(lockSpec.prefix() + call.getArgs()[0]);
        try {
            if (!lock.tryLock(8, TimeUnit.SECONDS)) {
                throw PaymentData.conflict("同一笔支付正在处理，请稍后查询");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "支付操作已中断");
        } catch (RedisException e) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "支付锁暂不可用");
        }
        try {
            return call.proceed();
        } finally {
            try {
                lock.unlock();
            } catch (RedisException | IllegalMonitorStateException e) {
                log.warn("支付锁释放未确认 error={}", e.getClass().getSimpleName());
            }
        }
    }
}
