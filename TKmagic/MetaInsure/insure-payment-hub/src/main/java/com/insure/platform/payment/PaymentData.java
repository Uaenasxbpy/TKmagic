package com.insure.platform.payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;

/** 流水固定保存首笔渠道、协议与金额，查单和重发均复用同一组值。 */
public final class PaymentData {
    private PaymentData() {}

    public record Row(String payNo, String bizOrderNo, String channelCode, String agreementNo,
                      BigDecimal amount, String payStatus, String channelTradeNo) {}
    public record Opened(Row row, boolean dispatch) {}
    public record Notice(String payNo, String channelTradeNo, BigDecimal amount, String status) {}
    public record Audit(String verifyStatus, String handleStatus, String channelTradeNo,
                        String traceId, LocalDateTime createdAt) {}
    public record View(String payNo, String bizOrderNo, String channelCode, String payStatus,
                       BigDecimal amount, String channelTradeNo, List<Audit> callbacks) {}
    public record Agreement(String agreementNo, String cardNoMask) {}
    record Order(String userId, BigDecimal premium, String status) {}

    static String identifier(String value, int max, String name) {
        if (value == null || value.isBlank() || value.length() > max || !value.equals(value.strip())
                || value.chars().anyMatch(Character::isISOControl)) {
            throw new BizException(ErrorCode.INVALID_REQUEST, name + " 缺失或格式无效");
        }
        return value;
    }

    static String newId(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "");
    }

    static BizException conflict(String message) {
        return new BizException(ErrorCode.PAYMENT_CONFLICT, message);
    }
}
