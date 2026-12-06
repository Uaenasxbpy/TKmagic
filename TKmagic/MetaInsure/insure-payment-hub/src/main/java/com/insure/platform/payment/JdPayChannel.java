package com.insure.platform.payment;

import java.math.BigDecimal;
import java.util.Map;

import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.PaySignatures;
import org.springframework.stereotype.Component;

import static com.insure.platform.payment.PaymentData.*;

@Component
public class JdPayChannel extends AbstractPayChannelTemplate {
    public JdPayChannel(PaymentStore store, PaySignatures signatures, PayGateway gateway, RecheckQueue queue) {
        super(store, signatures, gateway, queue, "/mock/jd");
    }

    @Override public String code() { return "JD_PAY"; }
    @Override String payField() { return "pay_no"; }
    @Override String tradeField() { return "channel_trade_no"; }
    @Override Map<String,String> acknowledgement() { return Map.of("code", "SUCCESS"); }

    @Override
    String agreement(String supplied) {
        if (supplied != null && !supplied.isBlank()) throw new BizException(ErrorCode.INVALID_REQUEST, "京东支付不使用签约协议");
        return null;
    }

    @Override
    Map<String,Object> body(Row row) {
        return Map.of("pay_no", row.payNo(), "biz_order_no", row.bizOrderNo(), "amount_fen", row.amount().movePointRight(2).longValueExact());
    }

    @Override
    Notice notice(Map<String,Object> fields) {
        if (!(fields.get("amount_fen") instanceof Number cents) || !cents.toString().matches("[0-9]{1,12}")) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "京东回调金额须为整数分");
        }
        return new Notice(text(fields, payField()), text(fields, tradeField()), new BigDecimal(cents.toString()).movePointLeft(2),
                status(text(fields, "trade_status"), "TRADE_SUCCESS", "TRADE_FAILED", "TRADE_CLOSED"));
    }
}
