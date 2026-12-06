package com.insure.platform.payment;

import java.util.Map;
import java.util.Optional;

import com.insure.platform.common.TraceIdFilter;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class PayGateway {
    private static final ParameterizedTypeReference<Map<String,Object>> JSON = new ParameterizedTypeReference<>() {};
    private final RestClient client;

    public PayGateway(RestClient.Builder builder, @Value("${mock.base-url:http://localhost:8081}") String baseUrl) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(1500);
        requests.setReadTimeout(2500);
        client = builder.baseUrl(baseUrl).requestFactory(requests)
                .requestInterceptor((request, body, chain) -> {
                    String trace = MDC.get(TraceIdFilter.MDC_KEY);
                    if (trace != null) request.getHeaders().set(TraceIdFilter.HEADER, trace);
                    return chain.execute(request, body);
                }).build();
    }

    public void submit(String path, Map<String,Object> signed) {
        client.post().uri(path + "/pay").body(signed).retrieve().toBodilessEntity();
    }

    public Optional<Map<String,Object>> query(String path, String payNo) {
        try {
            Map<String,Object> response = client.get().uri(path + "/query/{payNo}", payNo).retrieve().body(JSON);
            if (response == null) throw new IllegalStateException("渠道查单响应为空");
            return Optional.of(response);
        } catch (HttpClientErrorException.NotFound missing) {
            return Optional.empty();
        }
    }
}
