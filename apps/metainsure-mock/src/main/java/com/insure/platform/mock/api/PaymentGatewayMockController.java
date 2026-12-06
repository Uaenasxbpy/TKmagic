package com.insure.platform.mock.api;

import com.insure.platform.common.crypto.ChannelSignatureService;
import com.insure.platform.mock.persistence.MockLedgerRepository;
import com.insure.platform.mock.service.CallbackDeliveryService;
import com.insure.platform.mock.service.FaultControlService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
public class PaymentGatewayMockController {
    public static final String BANK = ChannelSignatureService.CHANNEL_BANK_BIND;
    public static final String JD = ChannelSignatureService.CHANNEL_JD_PAY;
    private static final Pattern YUAN = Pattern.compile("[0-9]{1,10}\\.[0-9]{2}");

    private final ChannelSignatureService signatures;
    private final MockLedgerRepository ledger;
    private final FaultControlService fault;
    private final CallbackDeliveryService callbacks;

    public PaymentGatewayMockController(ChannelSignatureService signatures, MockLedgerRepository ledger,
                                        FaultControlService fault, CallbackDeliveryService callbacks) {
        this.signatures = signatures;
        this.ledger = ledger;
        this.fault = fault;
        this.callbacks = callbacks;
    }

    public record Acknowledgment(boolean accepted) {}

    @PostMapping("/mock/bank/pay")
    public Acknowledgment bank(@RequestBody Map<String, Object> body) {
        verify(BANK, body);
        if (!(body.get("amount") instanceof String raw) || !YUAN.matcher(raw).matches()) throw invalidAmount();
        return accept(BANK, body.get("payNo"), body.get("bizOrderNo"), new BigDecimal(raw),
                MockLedgerRepository.identifier(body.get("agreementNo"), "agreementNo"));
    }

    @PostMapping("/mock/jd/pay")
    public Acknowledgment jd(@RequestBody Map<String, Object> body) {
        verify(JD, body);
        Object fen = body.get("amount_fen");
        if (!(fen instanceof Integer || fen instanceof Long || fen instanceof BigInteger)) throw invalidAmount();
        return accept(JD, body.get("pay_no"), body.get("biz_order_no"), new BigDecimal(fen.toString()).movePointLeft(2), null);
    }

    private void verify(String channel, Map<String, Object> body) {
        if (!signatures.verifyRequest(channel, body)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "渠道请求验签失败");
        }
    }

    private Acknowledgment accept(String channel, Object payNo, Object bizNo, BigDecimal yuan, String agreement) {
        if (yuan.signum() <= 0 || yuan.precision() > 12) throw invalidAmount();
        MockLedgerRepository.Acceptance accepted = ledger.accept(channel,
                MockLedgerRepository.identifier(payNo, "payNo"),
                MockLedgerRepository.identifier(bizNo, "bizOrderNo"), yuan, agreement);
        if (accepted.created()) callbacks.schedule(channel, signedResult(accepted.trade()), fault.current());
        return new Acknowledgment(true);
    }

    private static ResponseStatusException invalidAmount() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "须提交有效正金额，银行使用两位小数的元，京东使用整数分");
    }

    @GetMapping("/mock/bank/query/{payNo}")
    public Map<String, Object> bankQuery(@PathVariable String payNo) {
        return signedResult(ledger.find(payNo, BANK));
    }

    @GetMapping("/mock/jd/query/{payNo}")
    public Map<String, Object> jdQuery(@PathVariable String payNo) {
        return signedResult(ledger.find(payNo, JD));
    }

    Map<String, Object> signedResult(MockLedgerRepository.Trade trade) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (BANK.equals(trade.channel())) {
            result.put("payNo", trade.payNo());
            result.put("channelTradeNo", trade.tradeNo());
            result.put("amount", trade.amount().setScale(2).toPlainString());
            result.put("statusCode", "0000");
        } else {
            result.put("pay_no", trade.payNo());
            result.put("channel_trade_no", trade.tradeNo());
            result.put("amount_fen", trade.amount().movePointRight(2).longValueExact());
            result.put("trade_status", "TRADE_SUCCESS");
        }
        result.put("sign", signatures.signResponse(trade.channel(), result));
        return result;
    }
}
