package com.insure.platform.common;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.PropertySource;
import org.springframework.stereotype.Component;

/** 模拟渠道共用的签名契约。方向、渠道和全部业务字段都纳入签名，验签每次新建算法实例。 */
@Component
@PropertySource("classpath:demo-payment-keys.properties")
public final class PaySignatures {
    private final PrivateKey merchantPrivate;
    private final PublicKey merchantPublic;
    private final PrivateKey bankPrivate;
    private final PublicKey bankPublic;
    private final SecretKeySpec jdSecret;

    public PaySignatures(@Value("${demo.pay.merchant-private}") String merchantPrivate,
                         @Value("${demo.pay.merchant-public}") String merchantPublic,
                         @Value("${demo.pay.bank-private}") String bankPrivate,
                         @Value("${demo.pay.bank-public}") String bankPublic,
                         @Value("${demo.pay.jd-key}") String jdKey) throws GeneralSecurityException {
        KeyFactory factory = KeyFactory.getInstance("RSA");
        Base64.Decoder decoder = Base64.getDecoder();
        this.merchantPrivate = factory.generatePrivate(new PKCS8EncodedKeySpec(decoder.decode(merchantPrivate)));
        this.merchantPublic = factory.generatePublic(new X509EncodedKeySpec(decoder.decode(merchantPublic)));
        this.bankPrivate = factory.generatePrivate(new PKCS8EncodedKeySpec(decoder.decode(bankPrivate)));
        this.bankPublic = factory.generatePublic(new X509EncodedKeySpec(decoder.decode(bankPublic)));
        this.jdSecret = new SecretKeySpec(decoder.decode(jdKey), "HmacSHA256");
    }

    public String signRequest(String channel, Map<String, ?> fields) {
        return sign(channel, "REQUEST", fields, merchantPrivate);
    }

    public String signResponse(String channel, Map<String, ?> fields) {
        return sign(channel, "RESPONSE", fields, bankPrivate);
    }

    public boolean verifyRequest(String channel, Map<String, ?> fields) {
        return verify(channel, "REQUEST", fields, merchantPublic);
    }

    public boolean verifyResponse(String channel, Map<String, ?> fields) {
        return verify(channel, "RESPONSE", fields, bankPublic);
    }

    private String sign(String channel, String direction, Map<String, ?> fields, PrivateKey key) {
        byte[] data = canonical(channel, direction, fields);
        try {
            byte[] signed;
            if ("JD_PAY".equals(channel)) {
                signed = hmac(data);
            } else if ("BANK_BIND_PAY".equals(channel)) {
                Signature rsa = Signature.getInstance("SHA256withRSA");
                rsa.initSign(key);
                rsa.update(data);
                signed = rsa.sign();
            } else {
                throw new IllegalArgumentException("不支持的渠道");
            }
            return Base64.getEncoder().encodeToString(signed);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("渠道签名初始化失败", e);
        }
    }

    private boolean verify(String channel, String direction, Map<String, ?> fields, PublicKey key) {
        if (fields == null || !(fields.get("sign") instanceof String encoded) || encoded.length() > 1024) {
            return false;
        }
        try {
            byte[] signed = Base64.getDecoder().decode(encoded);
            byte[] data = canonical(channel, direction, fields);
            if ("JD_PAY".equals(channel)) {
                return MessageDigest.isEqual(hmac(data), signed);
            }
            if (!"BANK_BIND_PAY".equals(channel)) {
                return false;
            }
            Signature rsa = Signature.getInstance("SHA256withRSA");
            rsa.initVerify(key);
            rsa.update(data);
            return rsa.verify(signed);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            return false;
        }
    }

    private byte[] hmac(byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(jdSecret);
        return mac.doFinal(data);
    }

    // 先排序，再分别写入字段名和值的字节长度，字段值中的分隔符不会改变报文含义。
    private static byte[] canonical(String channel, String direction, Map<String, ?> fields) {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            write(out, channel);
            write(out, direction);
            for (var entry : new TreeMap<>(fields).entrySet()) {
                if ("sign".equals(entry.getKey())) continue;
                Object value = entry.getValue();
                if (!(value instanceof String || value instanceof Number || value instanceof Boolean)) {
                    throw new IllegalArgumentException("签名字段必须为标量");
                }
                write(out, entry.getKey());
                write(out, value.toString());
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    private static void write(DataOutputStream out, String text) throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        out.writeInt(data.length);
        out.write(data);
    }
}
