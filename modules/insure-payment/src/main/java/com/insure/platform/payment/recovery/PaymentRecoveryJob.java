package com.insure.platform.payment.recovery;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.payment.application.PaymentSettlement;
import com.insure.platform.payment.channel.AbstractPayChannelTemplate;
import com.insure.platform.payment.channel.PayChannelFactory;
import com.insure.platform.payment.persistence.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static com.insure.platform.payment.domain.PaymentData.*;

@Component
public class PaymentRecoveryJob {
    private static final Logger log = LoggerFactory.getLogger(PaymentRecoveryJob.class);
    private final PaymentRepository store;
    private final PayChannelFactory channels;
    private final PaymentSettlement settlement;
    private final RecheckQueue queue;

    public PaymentRecoveryJob(PaymentRepository store, PayChannelFactory channels,
                              PaymentSettlement settlement, RecheckQueue queue) {
        this.store = store;
        this.channels = channels;
        this.settlement = settlement;
        this.queue = queue;
    }

    @Scheduled(fixedDelay = 250, scheduler = "paymentScheduler")
    public void consume() {
        for (int i = 0; i < 12; i++) {
            String payNo = queue.poll();
            if (payNo == null) return;
            check(payNo);
        }
    }

    @Scheduled(fixedDelay = 10000, initialDelay = 10000, scheduler = "paymentScheduler")
    public void scan() {
        store.overdue(Timestamp.from(Instant.now().minusSeconds(12))).forEach(this::check);
    }

    private void check(String payNo) {
        try {
            Row row = store.required(payNo);
            if (!"PAYING".equals(row.payStatus())) return;
            store.touch(payNo);
            AbstractPayChannelTemplate channel = channels.channel(row.channelCode());
            Optional<Map<String, Object>> remote = channel.query(payNo);
            if (remote.isEmpty()) {
                channel.dispatch(row);
                queue.schedule(payNo);
                return;
            }
            if (!channel.authentic(remote.get())) {
                throw new BizException(ErrorCode.INVALID_SIGNATURE, "查单签名校验失败");
            }
            settlement.accept(payNo, row.channelCode(), channel.notice(remote.get()), null);
        } catch (RuntimeException retryable) {
            log.warn("支付补偿待重试 payNo={} error={}", payNo, retryable.getClass().getSimpleName());
        }
    }
}
