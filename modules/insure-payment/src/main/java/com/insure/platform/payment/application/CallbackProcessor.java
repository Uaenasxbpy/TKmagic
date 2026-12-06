package com.insure.platform.payment.application;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.payment.channel.AbstractPayChannelTemplate;
import com.insure.platform.payment.channel.PayChannelFactory;
import com.insure.platform.payment.domain.PaymentData;
import com.insure.platform.payment.persistence.CallbackAuditRepository;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class CallbackProcessor {
    private final CallbackAuditRepository audits;
    private final PayChannelFactory channels;
    private final PaymentSettlement settlement;
    private final ObjectReader reader;

    public CallbackProcessor(CallbackAuditRepository audits, PayChannelFactory channels,
                             PaymentSettlement settlement, ObjectMapper mapper) {
        this.audits = audits;
        this.channels = channels;
        this.settlement = settlement;
        this.reader = mapper.readerFor(new TypeReference<Map<String, Object>>() {})
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    public Map<String, String> process(String channelCode, String body) {
        String raw = body == null ? "" : body;
        long logId = audits.begin(channelCode, raw);
        AbstractPayChannelTemplate channel = channels.channel(channelCode);
        if (raw.length() > CallbackAuditRepository.MAX_BODY_CHARS) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "回调报文过长");
        }
        Map<String, Object> fields;
        try {
            fields = reader.readValue(raw);
        } catch (JsonProcessingException e) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "回调 JSON 无效");
        }
        if (fields == null) throw new BizException(ErrorCode.INVALID_REQUEST, "回调内容为空");
        boolean valid = channel.authentic(fields);
        audits.verified(logId, fields.get(channel.payField()), fields.get(channel.tradeField()), valid);
        if (!valid) throw new BizException(ErrorCode.INVALID_SIGNATURE, "回调签名校验失败");
        PaymentData.Notice notice = channel.notice(fields);
        settlement.accept(notice.payNo(), channelCode, notice, logId);
        return channel.acknowledgement();
    }
}
