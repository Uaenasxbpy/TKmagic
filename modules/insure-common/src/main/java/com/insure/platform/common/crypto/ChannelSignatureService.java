package com.insure.platform.common.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
import java.util.Objects;
import java.util.TreeMap;

/**
 * 支付渠道签名与验签服务。
 * 方向、渠道和全部业务标量字段均纳入规范化字节流；商户侧与渠道侧各自只装配本方私钥与对方公钥，避免越权持钥。
 */
public final class ChannelSignatureService {
    public static final String CHANNEL_BANK_BIND = "BANK_BIND_PAY";
    public static final String CHANNEL_JD_PAY = "JD_PAY";

    private final PrivateKey merchantPrivate;
    private final PublicKey merchantPublic;
    private final PrivateKey bankPrivate;
    private final PublicKey bankPublic;
    private final SecretKeySpec jdSecret;

    private ChannelSignatureService(PrivateKey merchantPrivate, PublicKey merchantPublic,
                                    PrivateKey bankPrivate, PublicKey bankPublic, SecretKeySpec jdSecret) {
        this.merchantPrivate = merchantPrivate;
        this.merchantPublic = merchantPublic;
        this.bankPrivate = bankPrivate;
        this.bankPublic = bankPublic;
        this.jdSecret = Objects.requireNonNull(jdSecret, "jdSecret 不能为空");
    }

    /** 商户侧实例：仅持有商户私钥、银行公钥和京东对称密钥。 */
    public static ChannelSignatureService forMerchant(String merchantPrivateKey, String bankPublicKey, String jdKey)
            throws GeneralSecurityException {
        return new ChannelSignatureService(
                decodePrivate(merchantPrivateKey),
                null,
                null,
                decodePublic(bankPublicKey),
                decodeHmac(jdKey));
    }

    /** 渠道侧（Mock 网关）实例：仅持有银行私钥、商户公钥和京东对称密钥。 */
    public static ChannelSignatureService forChannel(String bankPrivateKey, String merchantPublicKey, String jdKey)
            throws GeneralSecurityException {
        return new ChannelSignatureService(
                null,
                decodePublic(merchantPublicKey),
                decodePrivate(bankPrivateKey),
                null,
                decodeHmac(jdKey));
    }

    public String signRequest(String channel, Map<String, ?> fields) {
        if (CHANNEL_BANK_BIND.equals(channel) && merchantPrivate == null) {
            throw new IllegalStateException("当前签名实例未装配商户私钥");
        }
        return sign(channel, "REQUEST", fields, merchantPrivate);
    }

    public String signResponse(String channel, Map<String, ?> fields) {
        if (CHANNEL_BANK_BIND.equals(channel) && bankPrivate == null) {
            throw new IllegalStateException("当前签名实例未装配渠道私钥");
        }
        return sign(channel, "RESPONSE", fields, bankPrivate);
    }

    public boolean verifyRequest(String channel, Map<String, ?> fields) {
        if (CHANNEL_BANK_BIND.equals(channel) && merchantPublic == null) {
            throw new IllegalStateException("当前签名实例未装配商户公钥");
        }
        return verify(channel, "REQUEST", fields, merchantPublic);
    }

    public boolean verifyResponse(String channel, Map<String, ?> fields) {
        if (CHANNEL_BANK_BIND.equals(channel) && bankPublic == null) {
            throw new IllegalStateException("当前签名实例未装配渠道公钥");
        }
        return verify(channel, "RESPONSE", fields, bankPublic);
    }

    private String sign(String channel, String direction, Map<String, ?> fields, PrivateKey key) {
        byte[] data = canonical(channel, direction, fields);
        try {
            byte[] signed;
            if (CHANNEL_JD_PAY.equals(channel)) {
                signed = hmac(data);
            } else if (CHANNEL_BANK_BIND.equals(channel)) {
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
            if (CHANNEL_JD_PAY.equals(channel)) {
                return MessageDigest.isEqual(hmac(data), signed);
            }
            if (!CHANNEL_BANK_BIND.equals(channel)) {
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

    private static PrivateKey decodePrivate(String base64) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }

    private static PublicKey decodePublic(String base64) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }

    private static SecretKeySpec decodeHmac(String base64) {
        return new SecretKeySpec(Base64.getDecoder().decode(base64), "HmacSHA256");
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
