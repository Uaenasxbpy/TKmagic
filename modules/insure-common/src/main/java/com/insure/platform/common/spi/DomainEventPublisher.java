package com.insure.platform.common.spi;

/** 支付提交后请求承保。订单的 PAID 状态也是进程发生中断后的持久化补偿依据。 */
public interface DomainEventPublisher {
    void policyRequested(String orderNo);
}
