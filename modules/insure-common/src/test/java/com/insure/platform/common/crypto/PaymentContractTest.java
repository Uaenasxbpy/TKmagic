package com.insure.platform.common.crypto;

import com.insure.platform.common.model.PayStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaymentContractTest {
    private static final String TEST_HMAC = Base64.getEncoder().encodeToString("metainsure-test-hmac-secret-32b!".getBytes());

    @ParameterizedTest
    @ValueSource(strings = {"JD_PAY", "BANK_BIND_PAY"})
    void signaturesBindDirectionAndAllFieldsWithIsolatedMerchantAndChannelKeys(String channel) throws Exception {
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        KeyPair merchantKeys = rsa.generateKeyPair();
        KeyPair bankKeys = rsa.generateKeyPair();
        Base64.Encoder b64 = Base64.getEncoder();

        var merchant = ChannelSignatureService.forMerchant(
                b64.encodeToString(merchantKeys.getPrivate().getEncoded()),
                b64.encodeToString(bankKeys.getPublic().getEncoded()),
                TEST_HMAC);
        var gateway = ChannelSignatureService.forChannel(
                b64.encodeToString(bankKeys.getPrivate().getEncoded()),
                b64.encodeToString(merchantKeys.getPublic().getEncoded()),
                TEST_HMAC);

        var fields = new LinkedHashMap<String, Object>(Map.of("amount", "90.00", "trade", "DEMO01"));
        var signed = new LinkedHashMap<String, Object>();
        signed.put("trade", "DEMO01");
        signed.put("amount", "90.00");
        signed.put("sign", merchant.signRequest(channel, fields));

        assertTrue(gateway.verifyRequest(channel, signed));
        assertFalse(merchant.verifyResponse(channel, signed));

        signed.put("sign", gateway.signResponse(channel, fields));
        assertTrue(merchant.verifyResponse(channel, signed));

        signed.put("amount", "91.00");
        assertFalse(merchant.verifyResponse(channel, signed));

        if ("BANK_BIND_PAY".equals(channel)) {
            assertThrows(IllegalStateException.class, () -> merchant.signResponse(channel, fields));
            assertThrows(IllegalStateException.class, () -> gateway.signRequest(channel, fields));
        }
    }

    @Test
    void terminalPaymentStatesCannotBeReopened() {
        assertTrue(PayStatus.INIT.canTransitionTo(PayStatus.PAYING));
        assertTrue(PayStatus.PAYING.canTransitionTo(PayStatus.SUCCESS));
        assertFalse(PayStatus.INIT.canTransitionTo(PayStatus.SUCCESS));
        for (PayStatus end : new PayStatus[]{PayStatus.SUCCESS, PayStatus.CLOSED, PayStatus.FAILED}) {
            for (PayStatus next : PayStatus.values()) {
                assertFalse(end.canTransitionTo(next));
            }
        }
    }
}
