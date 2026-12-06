package com.insure.platform.order.application;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.model.OrderStatus;
import com.insure.platform.common.model.ProductMetaConfig;
import com.insure.platform.common.model.Terminal;
import com.insure.platform.order.acl.PolicyAdapter;
import com.insure.platform.order.acl.UnderwriteAdapter;
import com.insure.platform.order.domain.InsureOrderBO;
import com.insure.platform.order.domain.OrderSnapshot;
import com.insure.platform.order.persistence.OrderRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderProcessingTest {
    private final ObjectMapper json = new ObjectMapper();
    private final OrderRepository db = mock(OrderRepository.class);
    private final UnderwriteAdapter underwriter = mock(UnderwriteAdapter.class);
    private final PolicyAdapter policies = mock(PolicyAdapter.class);
    private final OrderProcessor processor = new OrderProcessor(db, json, underwriter, policies);

    private static final InsureOrderBO INPUT = new InsureOrderBO("MED", Terminal.APP, "U1", "被保险人", "doc",
            30, null, BigDecimal.valueOf(1000000), true, Map.of("occupationClass", 2, "premium", 1));

    private OrderSnapshot snapshot(Map<String, String> policy) {
        var config = new ProductMetaConfig("MED", "医疗险", 1, List.of(), List.of(), null,
                Map.of("underwriteSystem", Map.of("occupationClass", "job", "orderNo", "ref"),
                        "policySystem", policy), List.of());
        return OrderSnapshot.capture("O1", INPUT, new BigDecimal("260.50"), config);
    }

    @Test
    void snapshotsMappingsAndServerPriceBeforeLaterConfigurationChanges() throws Exception {
        var rules = new LinkedHashMap<>(Map.of("premium", "collected", "underwriteNo", "uw_ref"));
        var saved = snapshot(rules);
        rules.put("premium", "renamed");
        var restored = json.readerFor(OrderSnapshot.class)
                .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .<OrderSnapshot>readValue(json.writeValueAsString(saved));
        assertThat(restored.underwritePayload()).containsExactlyInAnyOrderEntriesOf(Map.of("job", 2, "ref", "O1"));
        assertThat(restored.policyPayload("UW01")).containsEntry("uw_ref", "UW01").doesNotContainKey("renamed");
        assertThat((BigDecimal) restored.policyPayload("UW01").get("collected")).isEqualByComparingTo("260.50");
    }

    @Test
    void refusesAmbiguousOrUnknownMappingBeforeRegistration() {
        assertThatThrownBy(() -> snapshot(Map.of("premium", "x", "userId", "x"))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> snapshot(Map.of("unknown", "x"))).isInstanceOf(BizException.class);
    }

    @Test
    void onlyClaimedPaidOrderTriggersPolicyAndCasWrite() throws Exception {
        var saved = snapshot(Map.of("underwriteNo", "uw_ref"));
        var work = new OrderRepository.Work("O1", OrderStatus.PAID, json.writeValueAsString(saved), "UW1");
        when(db.claim("O1")).thenReturn(work, (OrderRepository.Work) null);
        when(policies.issue(eq("O1"), any(), eq("UW1"))).thenReturn("POL1");
        processor.advance("O1");
        processor.advance("O1");
        verify(policies).issue(eq("O1"), any(), eq("UW1"));
        verify(db).issued("O1", "POL1");
        verifyNoInteractions(underwriter);
    }

    @Test
    void aConfirmedDeclineAndAnUncertainUnderwritingResultAreDistinct() throws Exception {
        var saved = snapshot(Map.of("premium", "premium"));
        var work = new OrderRepository.Work("O1", OrderStatus.UNDERWRITING, json.writeValueAsString(saved), null);
        when(underwriter.apply(eq("O1"), any())).thenThrow(new IllegalStateException("timeout"))
                .thenReturn(new UnderwriteAdapter.Decision(false, null, "规则拒绝"));
        processor.process(work);
        verifyNoInteractions(db);
        processor.process(work);
        verify(db).underwritten("O1", false, null);
        verifyNoInteractions(policies);
    }
}
