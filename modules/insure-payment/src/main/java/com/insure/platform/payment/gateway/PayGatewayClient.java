package com.insure.platform.payment.gateway;

import com.insure.platform.common.http.TraceIdClientInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Optional;

@Component
public class PayGatewayClient {
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {};
    private final RestClient client;

    public PayGatewayClient(RestClient.Builder builder, @Value("${downstream.base-url:${mock.base-url:http://localhost:8081}}") String baseUrl) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(1500);
        requests.setReadTimeout(2500);
        client = builder.baseUrl(baseUrl)
                .requestFactory(requests)
                .requestInterceptor(TraceIdClientInterceptor.INSTANCE)
                .build();
    }

    public void submit(String path, Map<String, Object> signed) {
        client.post().uri(path + "/pay").body(signed).retrieve().toBodilessEntity();
    }

    public Optional<Map<String, Object>> query(String path, String payNo) {
        try {
            Map<String, Object> response = client.get().uri(path + "/query/{payNo}", payNo).retrieve().body(JSON);
            if (response == null) throw new IllegalStateException("渠道查单响应为空");
            return Optional.of(response);
        } catch (HttpClientErrorException.NotFound missing) {
            return Optional.empty();
        }
    }
}
