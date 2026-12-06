package com.insure.platform.payment.channel;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class PayChannelFactory {
    private final Map<String, AbstractPayChannelTemplate> channels;

    public PayChannelFactory(List<AbstractPayChannelTemplate> channels) {
        this.channels = channels.stream()
                .collect(Collectors.toUnmodifiableMap(AbstractPayChannelTemplate::code, Function.identity()));
    }

    public AbstractPayChannelTemplate channel(String code) {
        var channel = code == null ? null : channels.get(code);
        if (channel == null) throw new BizException(ErrorCode.INVALID_REQUEST, "不支持的支付渠道");
        return channel;
    }
}
