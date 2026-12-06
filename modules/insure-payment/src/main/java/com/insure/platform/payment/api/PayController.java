package com.insure.platform.payment.api;

import com.insure.platform.common.web.ApiResponse;
import com.insure.platform.payment.application.CallbackProcessor;
import com.insure.platform.payment.channel.PayChannelFactory;
import com.insure.platform.payment.persistence.PaymentRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

import static com.insure.platform.payment.domain.PaymentData.*;

@RestController
@RequestMapping("/api/v1/pay")
@Tag(name = "聚合支付", description = "银行绑卡签约、统一下单支付、渠道签名回调及支付流水查询")
public class PayController {
    public record Bind(String userId, String bankCode, String cardNo) {}
    public record Unified(String bizOrderNo, String channelCode, String agreementNo) {}
    public record Started(String payNo, String bizOrderNo, String channelCode, String payStatus, BigDecimal amount) {}

    private final PaymentRepository store;
    private final PayChannelFactory channels;
    private final CallbackProcessor callbacks;

    public PayController(PaymentRepository store, PayChannelFactory channels, CallbackProcessor callbacks) {
        this.store = store;
        this.channels = channels;
        this.callbacks = callbacks;
    }

    @PostMapping("/bank/bind")
    @Operation(summary = "银行卡签约并获取协议号（仅持久化脱敏掩码）")
    public ApiResponse<Agreement> bind(@RequestBody Bind request) {
        return ApiResponse.ok(store.bind(request.userId(), request.bankCode(), request.cardNo()));
    }

    @PostMapping("/unified")
    @Operation(summary = "发起统一支付（服务端按核定保费开立流水并保证幂等）")
    public ApiResponse<Started> pay(@RequestBody Unified request) {
        String bizNo = identifier(request.bizOrderNo(), 64, "bizOrderNo");
        Row row = channels.channel(request.channelCode()).pay(bizNo, request.agreementNo());
        return ApiResponse.ok(new Started(row.payNo(), row.bizOrderNo(), row.channelCode(), row.payStatus(), row.amount()));
    }

    @PostMapping("/callback/{channelCode}")
    @Operation(summary = "接收支付渠道异步回调（先审计后验签，重复回调幂等应答）")
    public Map<String, String> callback(@PathVariable String channelCode, @RequestBody(required = false) String rawBody) {
        return callbacks.process(channelCode, rawBody);
    }

    @GetMapping("/orders/{bizOrderNo}")
    @Operation(summary = "按业务投保单号查询支付流水与回调审计")
    public ApiResponse<View> order(@PathVariable String bizOrderNo) {
        return ApiResponse.ok(store.view(identifier(bizOrderNo, 64, "bizOrderNo")));
    }
}
