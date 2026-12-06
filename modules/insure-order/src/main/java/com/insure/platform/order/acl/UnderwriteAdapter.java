package com.insure.platform.order.acl;

import com.insure.platform.order.domain.OrderSnapshot;
import org.springframework.stereotype.Component;

@Component
public class UnderwriteAdapter {
    public record Decision(Boolean approved, String underwriteNo, String reason) {}
    private final DownstreamClient downstream;

    public UnderwriteAdapter(DownstreamClient downstream) {
        this.downstream = downstream;
    }

    public Decision apply(String orderNo, OrderSnapshot snapshot) {
        Decision result = downstream.post("/mock/underwrite/apply", orderNo, snapshot.underwritePayload(), Decision.class);
        if (result == null || result.approved() == null
                || (result.approved() && (result.underwriteNo() == null || result.underwriteNo().isBlank()))
                || (result.underwriteNo() != null && result.underwriteNo().length() > 64)) {
            throw new IllegalStateException("下游核保响应缺少有效结论或核保编号");
        }
        return result;
    }
}
