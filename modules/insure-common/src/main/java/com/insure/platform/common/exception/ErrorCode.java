package com.insure.platform.common.exception;

/** 业务码区分具体原因，HTTP 状态码供调用方判断请求结果。 */
public enum ErrorCode {
    INVALID_CONFIG(40001, 400, "产品配置无效"),
    INVALID_REQUEST(40002, 400, "请求参数无效"),
    INVALID_SIGNATURE(40003, 400, "渠道签名无效"),
    PRODUCT_NOT_FOUND(40401, 404, "产品没有生效配置"),
    VERSION_NOT_FOUND(40402, 404, "产品版本不存在"),
    ORDER_NOT_FOUND(40403, 404, "投保单不存在"),
    PAYMENT_NOT_FOUND(40404, 404, "支付单不存在"),
    PAYMENT_CONFLICT(40901, 409, "支付状态或渠道不一致"),
    VALIDATION_FAILED(42201, 422, "投保字段校验失败"),
    UNDERWRITING_DECLINED(42202, 422, "不满足产品承保条件"),
    ENGINE_CONFIG_ERROR(42203, 422, "产品引擎配置无效"),
    RATE_CALC_ERROR(42204, 422, "保费计算失败"),
    CONFIG_UNAVAILABLE(50301, 503, "产品配置暂不可用"),
    SERVICE_UNAVAILABLE(50302, 503, "服务暂不可用"),
    INTERNAL_ERROR(50001, 500, "服务内部错误");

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
