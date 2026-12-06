package com.insure.platform.common;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class PaymentContractTest {
    @ParameterizedTest
    @ValueSource(strings = {"JD_PAY", "BANK_BIND_PAY"})
    void signaturesBindDirectionAndAllFieldsRegardlessOfKeyOrder(String channel) throws Exception {
        var props = new Properties();
        try (var in = getClass().getResourceAsStream("/demo-payment-keys.properties")) { props.load(in); }
        var keys = new PaySignatures(props.getProperty("demo.pay.merchant-private"), props.getProperty("demo.pay.merchant-public"),
                props.getProperty("demo.pay.bank-private"), props.getProperty("demo.pay.bank-public"), props.getProperty("demo.pay.jd-key"));
        var fields = new LinkedHashMap<String, Object>(Map.of("amount", "90.00", "trade", "DEMO01"));
        var signed = new LinkedHashMap<String, Object>();
        signed.put("trade", "DEMO01");
        signed.put("amount", "90.00");
        signed.put("sign", keys.signRequest(channel, fields));
        assertTrue(keys.verifyRequest(channel, signed));
        assertFalse(keys.verifyResponse(channel, signed));
        signed.put("sign", keys.signResponse(channel, fields));
        assertTrue(keys.verifyResponse(channel, signed));
        signed.put("amount", "91.00");
        assertFalse(keys.verifyResponse(channel, signed));
    }

    @Test
    void terminalPaymentStatesCannotBeReopened() {
        assertTrue(PayStatus.INIT.canTransitionTo(PayStatus.PAYING));
        assertTrue(PayStatus.PAYING.canTransitionTo(PayStatus.SUCCESS));
        assertFalse(PayStatus.INIT.canTransitionTo(PayStatus.SUCCESS));
        for (PayStatus end : new PayStatus[]{PayStatus.SUCCESS, PayStatus.CLOSED, PayStatus.FAILED}) {
            for (PayStatus next : PayStatus.values()) assertFalse(end.canTransitionTo(next));
        }
    }
}
