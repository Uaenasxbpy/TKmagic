package com.insure.platform.order.acl;

import com.insure.platform.order.domain.OrderSnapshot;
import org.springframework.stereotype.Component;

@Component
public class PolicyAdapter {
    public record Issued(String policyNo) {}
    private final DownstreamClient downstream;

    public PolicyAdapter(DownstreamClient downstream) {
        this.downstream = downstream;
    }

    public String issue(String orderNo, OrderSnapshot snapshot, String underwriteNo) {
        Issued result = downstream.post("/mock/policy/issue", orderNo, snapshot.policyPayload(underwriteNo), Issued.class);
        if (result == null || result.policyNo() == null || result.policyNo().isBlank() || result.policyNo().length() > 64) {
            throw new IllegalStateException("下游承保响应缺少有效保单编号");
        }
        return result.policyNo();
    }
}
