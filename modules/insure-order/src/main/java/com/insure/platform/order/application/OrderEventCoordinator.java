package com.insure.platform.order.application;

import com.insure.platform.common.spi.DomainEventPublisher;
import com.insure.platform.common.web.TraceIdFilter;
import com.insure.platform.order.persistence.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.Executor;

/** 数据库状态是可靠事件依据。使用平台统一托管线程池分发异步承保，重启或队列满时由扫表恢复。 */
@Component
public class OrderEventCoordinator implements DomainEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(OrderEventCoordinator.class);
    private final OrderRepository orders;
    private final OrderProcessor processor;
    private final Executor executor;

    public OrderEventCoordinator(OrderRepository orders, OrderProcessor processor,
                                 @Qualifier("orderBridgeExecutor") Executor executor) {
        this.orders = orders;
        this.processor = processor;
        this.executor = executor;
    }

    @Override
    public void policyRequested(String orderNo) {
        submit(orderNo, MDC.get(TraceIdFilter.MDC_KEY));
    }

    @Scheduled(fixedDelayString = "${order.sweep-ms:${bridge.sweep-ms:4000}}", initialDelay = 4000)
    public void recover() {
        orders.pending().forEach(no -> submit(no, null));
    }

    private void submit(String no, String parentTrace) {
        try {
            executor.execute(() -> {
                try (var ignored = MDC.putCloseable(TraceIdFilter.MDC_KEY,
                        parentTrace == null ? UUID.randomUUID().toString() : parentTrace)) {
                    processor.advance(no);
                } catch (RuntimeException e) {
                    log.warn("订单后台任务待重试 orderNo={} cause={}", no, e.getClass().getSimpleName());
                }
            });
        } catch (TaskRejectedException e) {
            log.debug("后台队列已满，等待下次扫表 orderNo={}", no);
        }
    }
}
