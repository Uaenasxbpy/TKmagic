package com.insure.platform.mock.api;

import com.insure.platform.common.crypto.ChannelSignatureService;
import com.insure.platform.mock.persistence.MockLedgerRepository;
import com.insure.platform.mock.service.CallbackDeliveryService;
import com.insure.platform.mock.service.FaultControlService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PaymentGatewayMockControllerTest {
    private static final String TEST_HMAC = Base64.getEncoder().encodeToString("metainsure-mock-test-hmac-key-32".getBytes());

    private final ChannelSignatureService merchantSigner;
    private final MockLedgerRepository ledger = mock(MockLedgerRepository.class);
    private final CallbackDeliveryService callbacks = mock(CallbackDeliveryService.class);
    private final PaymentGatewayMockController gateway;

    PaymentGatewayMockControllerTest() throws Exception {
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        KeyPair merchantKeys = rsa.generateKeyPair();
        KeyPair bankKeys = rsa.generateKeyPair();
        Base64.Encoder b64 = Base64.getEncoder();

        merchantSigner = ChannelSignatureService.forMerchant(
                b64.encodeToString(merchantKeys.getPrivate().getEncoded()),
                b64.encodeToString(bankKeys.getPublic().getEncoded()),
                TEST_HMAC);
        ChannelSignatureService channelSigner = ChannelSignatureService.forChannel(
                b64.encodeToString(bankKeys.getPrivate().getEncoded()),
                b64.encodeToString(merchantKeys.getPublic().getEncoded()),
                TEST_HMAC);
        gateway = new PaymentGatewayMockController(channelSigner, ledger, new FaultControlService(), callbacks);
    }

    private Map<String, Object> signedJd(Map<String, Object> input) {
        var signed = new LinkedHashMap<>(input);
        signed.put("sign", merchantSigner.signRequest(PaymentGatewayMockController.JD, input));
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
        var trade = new MockLedgerRepository.Trade("PAY_1", "ORD_1", PaymentGatewayMockController.JD, "TXN_1", amount, null);
        var input = signedJd(Map.of("amount_fen", 1009, "pay_no", "PAY_1", "biz_order_no", "ORD_1"));
        when(ledger.accept(PaymentGatewayMockController.JD, "PAY_1", "ORD_1", amount, null))
                .thenReturn(new MockLedgerRepository.Acceptance(trade, true))
                .thenReturn(new MockLedgerRepository.Acceptance(trade, false));
        assertThat(gateway.jd(input).accepted()).isTrue();
        assertThat(gateway.jd(input).accepted()).isTrue();
        verify(callbacks).schedule(eq(PaymentGatewayMockController.JD), argThat(body ->
                merchantSigner.verifyResponse(PaymentGatewayMockController.JD, body)
                        && Long.valueOf(1009).equals(body.get("amount_fen"))
                        && "TRADE_SUCCESS".equals(body.get("trade_status"))),
                eq(FaultControlService.Mode.NORMAL));
        verifyNoMoreInteractions(callbacks);
    }

    @Test
    void returnsSignedBankQueryWithTwoDecimalYuan() {
        var trade = new MockLedgerRepository.Trade("PAY_1", "ORD_1", PaymentGatewayMockController.BANK, "TXN_1", BigDecimal.TEN, "AGR_1");
        when(ledger.find("PAY_1", PaymentGatewayMockController.BANK)).thenReturn(trade);
        var result = gateway.bankQuery("PAY_1");
        assertThat(result).containsEntry("statusCode", "0000").containsEntry("amount", "10.00").doesNotContainKey("agreementNo");
        assertThat(merchantSigner.verifyResponse(PaymentGatewayMockController.BANK, result)).isTrue();
    }
}
