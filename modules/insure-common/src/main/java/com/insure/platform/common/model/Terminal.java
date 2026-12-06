package com.insure.platform.common.model;

import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;

import java.util.Locale;

/** 四端统一使用规范编码，历史小程序编码 MINI 仍可用于请求和配置。 */
public enum Terminal {
    APP, H5, MINI_APP, WECHAT_OFFICIAL;

    public static Terminal resolve(String header, String parameter) {
        Terminal first = parse(header);
        Terminal second = parse(parameter);
        if (first != null && second != null && first != second) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "X-Terminal 与 terminal 不一致");
        }
        return first != null ? first : second != null ? second : APP;
    }

    public boolean matches(String configured) {
        return name().equalsIgnoreCase(configured) || (this == MINI_APP && "MINI".equalsIgnoreCase(configured));
    }

    private static Terminal parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String code = text.strip().toUpperCase(Locale.ROOT);
        try {
            return code.equals("MINI") ? MINI_APP : valueOf(code);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.INVALID_REQUEST, "终端仅支持 APP、H5、MINI_APP、WECHAT_OFFICIAL");
        }
    }
}
