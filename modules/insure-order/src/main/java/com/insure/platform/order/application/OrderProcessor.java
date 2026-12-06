package com.insure.platform.order.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.insure.platform.common.model.OrderStatus;
import com.insure.platform.order.acl.PolicyAdapter;
import com.insure.platform.order.acl.UnderwriteAdapter;
import com.insure.platform.order.domain.OrderSnapshot;
import com.insure.platform.order.persistence.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** 首次提交、支付成功事件和后台补偿共用同一条 CAS 执行路径。 */
@Component
public class OrderProcessor {
    private static final Logger log = LoggerFactory.getLogger(OrderProcessor.class);
    private final OrderRepository orders;
    private final ObjectMapper json;
    private final UnderwriteAdapter underwriting;
    private final PolicyAdapter policies;

    public OrderProcessor(OrderRepository orders, ObjectMapper json, UnderwriteAdapter underwriting, PolicyAdapter policies) {
        this.orders = orders;
        this.json = json;
        this.underwriting = underwriting;
        this.policies = policies;
    }

    public void advance(String no) {
        var work = orders.claim(no);
        if (work == null) return;
        process(work);
    }

    public void process(OrderRepository.Work work) {
        String no = work.orderNo();
        try {
            OrderSnapshot snapshot = json.readValue(work.snapshot(), OrderSnapshot.class);
            if (work.state() == OrderStatus.UNDERWRITING) {
                var decision = underwriting.apply(no, snapshot);
                orders.underwritten(no, decision.approved(), decision.underwriteNo());
            } else if (work.state() == OrderStatus.PAID) {
                orders.issued(no, policies.issue(no, snapshot, work.underwriteNo()));
            }
        } catch (JsonProcessingException | RuntimeException e) {
            log.warn("下游处理待重试 orderNo={} state={} cause={}", no, work.state(), e.getClass().getSimpleName());
        }
    }
}
