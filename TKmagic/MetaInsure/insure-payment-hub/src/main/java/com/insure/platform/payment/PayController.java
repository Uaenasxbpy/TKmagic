package com.insure.platform.payment;

import java.math.BigDecimal;
import java.util.Map;

import com.insure.platform.common.ApiResponse;
import org.springframework.web.bind.annotation.*;

import static com.insure.platform.payment.PaymentData.*;

@RestController
@RequestMapping("/api/v1/pay")
public class PayController {
    public record Bind(String userId, String bankCode, String cardNo) {}
    public record Unified(String bizOrderNo, String channelCode, String agreementNo) {}
    public record Started(String payNo, String bizOrderNo, String channelCode, String payStatus, BigDecimal amount) {}
    private final PaymentStore store;
    private final PayChannelFactory channels;
    private final CallbackProcessor callbacks;

    public PayController(PaymentStore store, PayChannelFactory channels, CallbackProcessor callbacks) {
        this.store = store;
        this.channels = channels;
        this.callbacks = callbacks;
    }

    @PostMapping("/bank/bind")
    public ApiResponse<Agreement> bind(@RequestBody Bind request) {
        return ApiResponse.ok(store.bind(request.userId(), request.bankCode(), request.cardNo()));
    }

    @PostMapping("/unified")
    public ApiResponse<Started> pay(@RequestBody Unified request) {
        String bizNo = identifier(request.bizOrderNo(), 64, "bizOrderNo");
        Row row = channels.channel(request.channelCode()).pay(bizNo, request.agreementNo());
        return ApiResponse.ok(new Started(row.payNo(), row.bizOrderNo(), row.channelCode(), row.payStatus(), row.amount()));
    }

    @PostMapping("/callback/{channelCode}")
    public Map<String,String> callback(@PathVariable String channelCode, @RequestBody(required = false) String rawBody) {
        return callbacks.process(channelCode, rawBody);
    }

    @GetMapping("/orders/{bizOrderNo}")
    public ApiResponse<View> order(@PathVariable String bizOrderNo) {
        return ApiResponse.ok(store.view(identifier(bizOrderNo, 64, "bizOrderNo")));
    }
}
