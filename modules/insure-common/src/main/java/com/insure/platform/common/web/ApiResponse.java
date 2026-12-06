package com.insure.platform.common.web;

import com.insure.platform.common.exception.ErrorCode;
import org.slf4j.MDC;

/** 成功与失败响应都返回当前请求的 traceId，便于从页面定位服务日志。 */
public record ApiResponse<T>(int code, String message, String traceId, T data) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "成功", MDC.get(TraceIdFilter.MDC_KEY), data);
    }

    public static <T> ApiResponse<T> fail(ErrorCode error, String message) {
        return new ApiResponse<>(error.code(), message, MDC.get(TraceIdFilter.MDC_KEY), null);
    }
}
