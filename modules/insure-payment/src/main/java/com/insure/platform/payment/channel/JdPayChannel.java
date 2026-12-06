package com.insure.platform.payment.channel;

import com.insure.platform.common.crypto.ChannelSignatureService;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.payment.gateway.PayGatewayClient;
import com.insure.platform.payment.persistence.PaymentRepository;
import com.insure.platform.payment.recovery.RecheckQueue;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

import static com.insure.platform.payment.domain.PaymentData.*;

@Component
public class JdPayChannel extends AbstractPayChannelTemplate {
    public JdPayChannel(PaymentRepository store, ChannelSignatureService signatures,
                        PayGatewayClient gateway, RecheckQueue queue) {
        super(store, signatures, gateway, queue, "/mock/jd");
    }

    @Override public String code() { return ChannelSignatureService.CHANNEL_JD_PAY; }
    @Override public String payField() { return "pay_no"; }
    @Override public String tradeField() { return "channel_trade_no"; }
    @Override public Map<String, String> acknowledgement() { return Map.of("code", "SUCCESS"); }

    @Override
    protected String agreement(String supplied) {
        if (supplied != null && !supplied.isBlank()) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "京东支付不使用签约协议");
        }
        return null;
    }

    @Override
    protected Map<String, Object> body(Row row) {
        return Map.of("pay_no", row.payNo(), "biz_order_no", row.bizOrderNo(),
                "amount_fen", row.amount().movePointRight(2).longValueExact());
    }

    @Override
    public Notice notice(Map<String, Object> fields) {
        if (!(fields.get("amount_fen") instanceof Number cents) || !cents.toString().matches("[0-9]{1,12}")) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "京东回调金额须为整数分");
        }
        return new Notice(text(fields, payField()), text(fields, tradeField()),
                new BigDecimal(cents.toString()).movePointLeft(2),
                status(text(fields, "trade_status"), "TRADE_SUCCESS", "TRADE_FAILED", "TRADE_CLOSED"));
    }
}
