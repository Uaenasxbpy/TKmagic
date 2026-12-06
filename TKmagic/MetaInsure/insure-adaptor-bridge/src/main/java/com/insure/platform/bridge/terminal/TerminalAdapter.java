package com.insure.platform.bridge.terminal;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.insure.platform.bridge.order.InsureOrderBO;
import com.insure.platform.common.BizException;
import com.insure.platform.common.ErrorCode;
import com.insure.platform.common.ProductMetaConfig.UiField;
import com.insure.platform.common.Terminal;

import java.io.IOException;
import java.util.Locale;

/** 每端策略同时定义组件命名与订单入参转换。金额与日期在响应中保持统一单位。 */
public enum TerminalAdapter {
    APP("native-", null, (json, node, mapper) -> mapper.app(decode(json, node, OrderInputs.App.class), Terminal.APP)),
    H5("html-", null, (json, node, mapper) -> mapper.h5(decode(json, node, OrderInputs.H5.class), Terminal.H5)),
    MINI_APP("wx-", "请在小程序内确认投保信息授权",
            (json, node, mapper) -> mapper.mini(decode(json, node, OrderInputs.Mini.class), Terminal.MINI_APP)),
    WECHAT_OFFICIAL("wechat-", "请在公众号内确认投保信息授权",
            (json, node, mapper) -> mapper.official(decode(json, node, OrderInputs.Official.class), Terminal.WECHAT_OFFICIAL));

    @FunctionalInterface
    private interface Reader {
        InsureOrderBO read(ObjectMapper json, ObjectNode node, OrderMapper mapper) throws IOException;
    }

    private final String prefix;
    private final String hint;
    private final Reader reader;

    TerminalAdapter(String prefix, String hint, Reader reader) {
        this.prefix = prefix;
        this.hint = hint;
        this.reader = reader;
    }

    public static TerminalAdapter resolve(String header, String parameter) {
        return valueOf(Terminal.resolve(header, parameter).name());
    }

    public InsureOrderBO read(ObjectMapper json, ObjectNode body, OrderMapper mapper) {
        try {
            return reader.read(json, body, mapper);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "订单字段类型或金额格式不正确");
        }
    }

    private static <T> T decode(ObjectMapper json, ObjectNode body, Class<T> type) throws IOException {
        // 年龄与按分提交的金额必须是整数，避免反序列化时静默截断小数。
        return json.readerFor(type).without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(body);
    }

    String authorizationHint() { return hint; }
    String componentId(UiField field) {
        String kind = field.componentType() == null ? "input" : field.componentType().name().toLowerCase(Locale.ROOT);
        return prefix + kind;
    }
    String displayLabel(UiField field) {
        String label = field.label();
        if (hint == null || label == null) return label;
        return label.replace("被保险人", "被保人").replace("（人民币元）", "（元）");
    }
}
