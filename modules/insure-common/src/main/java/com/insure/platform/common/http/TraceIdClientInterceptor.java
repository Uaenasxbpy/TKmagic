package com.insure.platform.common.http;

import com.insure.platform.common.web.TraceIdFilter;
import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/** 统一向出站 HTTP 请求透传当前调用链的 X-Trace-Id。 */
public final class TraceIdClientInterceptor implements ClientHttpRequestInterceptor {
    public static final TraceIdClientInterceptor INSTANCE = new TraceIdClientInterceptor();

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);
        if (traceId != null && !request.getHeaders().containsKey(TraceIdFilter.HEADER)) {
            request.getHeaders().set(TraceIdFilter.HEADER, traceId);
        }
        return execution.execute(request, body);
    }
}
