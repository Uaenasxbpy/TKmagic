package com.insure.platform.mock;

import java.math.BigDecimal;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Properties;

import com.insure.platform.common.PaySignatures;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class GatewayEndpointsTest {
    private final PaySignatures signatures;
    private final MockLedger ledger = mock(MockLedger.class);
    private final CallbackDelivery callbacks = mock(CallbackDelivery.class);
    private final GatewayEndpoints gateway;

    GatewayEndpointsTest() throws Exception {
        var p = new Properties();
        try (var in = getClass().getResourceAsStream("/demo-payment-keys.properties")) { p.load(in); }
        signatures = new PaySignatures(p.getProperty("demo.pay.merchant-private"), p.getProperty("demo.pay.merchant-public"),
                p.getProperty("demo.pay.bank-private"), p.getProperty("demo.pay.bank-public"), p.getProperty("demo.pay.jd-key"));
        gateway = new GatewayEndpoints(signatures, ledger, new FaultControl(), callbacks);
    }

    private Map<String, Object> signedJd(Map<String, Object> input) {
        var signed = new LinkedHashMap<>(input);
        signed.put("sign", signatures.signRequest(GatewayEndpoints.JD, input));
        return signed;
    }

    @Test
    void rejectsUnsignedAndWrongUnitBeforeRecordingTrade() {
        assertThatThrownBy(() -> gateway.bank(Map.of("amount", "10.00"))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> gateway.jd(signedJd(Map.of("amount_fen", "1000")))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> gateway.jd(signedJd(Map.of("amount_fen", 1000.5)))).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(ledger, callbacks);
    }

    @Test
    void convertsFenExactlyAndAcknowledgesReplayWithoutAnotherCallback() {
        var amount = new BigDecimal("10.09");
        var trade = new MockLedger.Trade("PAY_1", "ORD_1", GatewayEndpoints.JD, "TXN_1", amount, null);
        var input = signedJd(Map.of("amount_fen", 1009, "pay_no", "PAY_1", "biz_order_no", "ORD_1"));
        when(ledger.accept(GatewayEndpoints.JD, "PAY_1", "ORD_1", amount, null))
                .thenReturn(new MockLedger.Acceptance(trade, true)).thenReturn(new MockLedger.Acceptance(trade, false));
        assertThat(gateway.jd(input).accepted()).isTrue();
        assertThat(gateway.jd(input).accepted()).isTrue();
        verify(callbacks).schedule(eq(GatewayEndpoints.JD), argThat(body -> signatures.verifyResponse(GatewayEndpoints.JD, body)
                && Long.valueOf(1009).equals(body.get("amount_fen")) && "TRADE_SUCCESS".equals(body.get("trade_status"))), eq(FaultControl.Mode.NORMAL));
        verifyNoMoreInteractions(callbacks);
    }

    @Test
    void returnsSignedBankQueryWithTwoDecimalYuan() {
        var trade = new MockLedger.Trade("PAY_1", "ORD_1", GatewayEndpoints.BANK, "TXN_1", BigDecimal.TEN, "AGR_1");
        when(ledger.find("PAY_1", GatewayEndpoints.BANK)).thenReturn(trade);
        var result = gateway.bankQuery("PAY_1");
        assertThat(result).containsEntry("statusCode", "0000").containsEntry("amount", "10.00").doesNotContainKey("agreementNo");
        assertThat(signatures.verifyResponse(GatewayEndpoints.BANK, result)).isTrue();
    }
}
