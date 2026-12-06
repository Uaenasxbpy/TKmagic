package com.insure.platform.order.acl;

import com.insure.platform.common.http.TraceIdClientInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

/** 请求体只包含配置显式映射的字段；幂等键放在独立请求头中，不依赖产品选择的报文格式。 */
@Component
public class DownstreamClient {
    private final RestClient client;

    public DownstreamClient(RestClient.Builder builder, @Value("${downstream.base-url:${mock.base-url:http://localhost:8081}}") String baseUrl) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(4));
        client = builder.baseUrl(baseUrl)
                .requestFactory(factory)
                .requestInterceptor(TraceIdClientInterceptor.INSTANCE)
                .build();
    }

    public <T> T post(String path, String orderNo, Map<String, Object> payload, Class<T> type) {
        return client.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Order-No", orderNo)
                .body(payload)
                .retrieve()
                .body(type);
    }
}
