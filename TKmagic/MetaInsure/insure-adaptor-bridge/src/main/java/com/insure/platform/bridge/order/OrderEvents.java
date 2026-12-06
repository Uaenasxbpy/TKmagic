package com.insure.platform.bridge.order;

import com.insure.platform.common.DomainEventPublisher;
import com.insure.platform.common.TraceIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import java.util.UUID;

/** 数据库状态是可靠事件依据。内存线程池提供低延迟分发，重启或队列满时仍可由扫表恢复。 */
@Component
public class OrderEvents implements DomainEventPublisher, DisposableBean {
    private static final Logger log = LoggerFactory.getLogger(OrderEvents.class);
    private final OrderRepository orders;
    private final OrderProcessor processor;
    private final ThreadPoolTaskExecutor pool = new ThreadPoolTaskExecutor();

    public OrderEvents(OrderRepository orders, OrderProcessor processor) {
        this.orders = orders;
        this.processor = processor;
        pool.setCorePoolSize(2);
        pool.setMaxPoolSize(4);
        pool.setQueueCapacity(64);
        pool.setThreadNamePrefix("order-bridge-");
        pool.initialize();
    }

    @Override
    public void policyRequested(String orderNo) {
        submit(orderNo, MDC.get(TraceIdFilter.MDC_KEY));
    }

    @Scheduled(fixedDelayString = "${bridge.sweep-ms:4000}", initialDelay = 4000)
    public void recover() {
        orders.pending().forEach(no -> submit(no, null));
    }

    private void submit(String no, String parentTrace) {
        try {
            pool.execute(() -> {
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

    @Override
    public void destroy() {
        pool.shutdown();
    }
}
