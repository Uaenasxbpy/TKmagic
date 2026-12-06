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
public class BankBindChannel extends AbstractPayChannelTemplate {
    public BankBindChannel(PaymentRepository store, ChannelSignatureService signatures,
                           PayGatewayClient gateway, RecheckQueue queue) {
        super(store, signatures, gateway, queue, "/mock/bank");
    }

    @Override public String code() { return ChannelSignatureService.CHANNEL_BANK_BIND; }
    @Override public String payField() { return "payNo"; }
    @Override public String tradeField() { return "channelTradeNo"; }
    @Override protected String agreement(String supplied) { return identifier(supplied, 64, "agreementNo"); }
    @Override public Map<String, String> acknowledgement() { return Map.of("statusCode", "0000"); }

    @Override
    protected Map<String, Object> body(Row row) {
        return Map.of("payNo", row.payNo(), "bizOrderNo", row.bizOrderNo(),
                "amount", row.amount().setScale(2).toPlainString(), "agreementNo", row.agreementNo());
    }

    @Override
    public Notice notice(Map<String, Object> fields) {
        if (!(fields.get("amount") instanceof String amount) || !amount.matches("[0-9]{1,10}\\.[0-9]{2}")) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "银行回调金额须为两位小数的元字符串");
        }
        return new Notice(text(fields, payField()), text(fields, tradeField()), new BigDecimal(amount),
                status(text(fields, "statusCode"), "0000", "FAILED", "CLOSED"));
    }
}
