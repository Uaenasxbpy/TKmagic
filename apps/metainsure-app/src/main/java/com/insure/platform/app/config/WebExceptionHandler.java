package com.insure.platform.app.config;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.insure.platform.common.exception.BizException;
import com.insure.platform.common.exception.ErrorCode;
import com.insure.platform.common.web.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 平台级全局异常处理：将业务异常和框架异常统一包装为携带 traceId 的 ApiResponse。 */
@RestControllerAdvice
public class WebExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(WebExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> business(BizException error) {
        return response(error.errorCode(), error.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> invalidJson(HttpMessageNotReadableException error) {
        String message = "请求体为空或 JSON 语法错误";
        if (error.getCause() instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
            String path = mapping.getPath().stream()
                    .map(part -> part.getFieldName() == null ? "[" + part.getIndex() + "]" : part.getFieldName())
                    .reduce((left, right) -> right.startsWith("[") ? left + right : left + "." + right)
                    .orElse("配置");
            message = path + " 类型或取值不正确";
        }
        return response(ErrorCode.INVALID_CONFIG, message);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> invalidParameter(MethodArgumentTypeMismatchException error) {
        return response(ErrorCode.INVALID_REQUEST, "参数 " + error.getName() + " 的格式不正确");
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiResponse<Void>> datastore(DataAccessException error) {
        log.error("数据访问失败", error);
        return response(ErrorCode.SERVICE_UNAVAILABLE, "数据服务暂不可用");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> unexpected(Exception error) {
        if (error instanceof ErrorResponse webError && webError.getStatusCode().is4xxClientError()) {
            return ResponseEntity.status(webError.getStatusCode())
                    .body(ApiResponse.fail(ErrorCode.INVALID_REQUEST, webError.getBody().getTitle()));
        }
        log.error("处理请求失败", error);
        return response(ErrorCode.INTERNAL_ERROR, "服务内部错误");
    }

    private ResponseEntity<ApiResponse<Void>> response(ErrorCode error, String message) {
        return ResponseEntity.status(error.httpStatus()).body(ApiResponse.fail(error, message));
    }
}
