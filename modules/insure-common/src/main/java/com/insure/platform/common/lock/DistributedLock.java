package com.insure.platform.common.lock;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 使用业务方法的首个参数作为锁键后缀，切面在业务方法返回（事务提交）后释放锁。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DistributedLock {
    String prefix();

    long waitSeconds() default 8;

    String busyMessage() default "资源正在处理中，请稍后查询";
}
