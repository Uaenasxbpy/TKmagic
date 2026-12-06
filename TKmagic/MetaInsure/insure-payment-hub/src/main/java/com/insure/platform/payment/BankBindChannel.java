package com.insure.platform.payment;

import java.math.BigDecimal;
import java.util.Map;

import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.PaySignatures;
import org.springframework.stereotype.Component;

import static com.insure.platform.payment.PaymentData.*;

@Component
public class BankBindChannel extends AbstractPayChannelTemplate {
    public BankBindChannel(PaymentStore store, PaySignatures signatures, PayGateway gateway, RecheckQueue queue) {
        super(store, signatures, gateway, queue, "/mock/bank");
    }

    @Override public String code() { return "BANK_BIND_PAY"; }
    @Override String payField() { return "payNo"; }
    @Override String tradeField() { return "channelTradeNo"; }
    @Override String agreement(String supplied) { return identifier(supplied, 64, "agreementNo"); }
    @Override Map<String,String> acknowledgement() { return Map.of("statusCode", "0000"); }

    @Override
    Map<String,Object> body(Row row) {
        return Map.of("payNo", row.payNo(), "bizOrderNo", row.bizOrderNo(), "amount", row.amount().setScale(2).toPlainString(),
                "agreementNo", row.agreementNo());
    }

    @Override
    Notice notice(Map<String,Object> fields) {
        if (!(fields.get("amount") instanceof String amount) || !amount.matches("[0-9]{1,10}\\.[0-9]{2}")) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "银行回调金额须为两位小数的元字符串");
        }
        return new Notice(text(fields, payField()), text(fields, tradeField()), new BigDecimal(amount),
                status(text(fields, "statusCode"), "0000", "FAILED", "CLOSED"));
    }
}
