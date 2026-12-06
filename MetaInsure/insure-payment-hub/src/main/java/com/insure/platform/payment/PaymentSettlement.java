package com.insure.platform.payment;

import com.insure.platform.common.DistributedLock;
import com.insure.platform.common.DomainEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import static com.insure.platform.payment.PaymentData.*;

@Service
public class PaymentSettlement {
    private static final Logger log = LoggerFactory.getLogger(PaymentSettlement.class);
    private final PaymentStore store;
    private final DomainEventPublisher events;
    public PaymentSettlement(PaymentStore store, DomainEventPublisher events) {
        this.store = store;
        this.events = events;
    }

    // 网关回调与主动查单共用这一把锁和同一条 CAS，只有首次提交成功的线程通知承保。
    @DistributedLock(prefix = "lock:pay:callback:")
    public void accept(String payNo, String channel, Notice notice, Long auditId) {
        if (!notice.payNo().equals(payNo)) throw conflict("渠道返回的支付单号不符");
        boolean requestPolicy;
        try {
            requestPolicy = store.settle(channel, notice, auditId);
        } catch (DuplicateKeyException collision) {
            Row owner = store.byTrade(notice.channelTradeNo()).orElseThrow(() -> conflict("渠道流水号冲突"));
            if (!owner.payNo().equals(payNo)) throw conflict("渠道流水号已被其他支付单使用");
            requestPolicy = store.settle(channel, notice, auditId);
        }
        if (requestPolicy) {
            String orderNo = store.required(payNo).bizOrderNo();
            try {
                events.policyRequested(orderNo);
            } catch (RuntimeException unavailable) {
                log.warn("立即承保通知失败，PAID 扫描将重试 orderNo={} error={}", orderNo, unavailable.getClass().getSimpleName());
            }
        }
    }
}
