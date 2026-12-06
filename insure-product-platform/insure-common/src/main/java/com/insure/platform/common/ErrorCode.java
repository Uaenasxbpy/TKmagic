package com.insure.platform.common;

/** 业务码区分具体原因，HTTP 状态码供调用方判断请求结果。 */
public enum ErrorCode {
    INVALID_CONFIG(40001, 400, "产品配置无效"),
    INVALID_REQUEST(40002, 400, "请求参数无效"),
    PRODUCT_NOT_FOUND(40401, 404, "产品没有生效配置"),
    VERSION_NOT_FOUND(40402, 404, "产品版本不存在"),
    CONFIG_UNAVAILABLE(50301, 503, "产品配置暂不可用"),
    SERVICE_UNAVAILABLE(50302, 503, "配置服务暂不可用"),
    INTERNAL_ERROR(50001, 500, "配置服务内部错误");

    private final int code;
    private final int httpStatus;
    private final String message;

    ErrorCode(int code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public int code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String message() {
        return message;
    }
}
