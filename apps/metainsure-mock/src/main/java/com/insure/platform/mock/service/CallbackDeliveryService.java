package com.insure.platform.mock.service;

import com.insure.platform.common.web.TraceIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** 模拟渠道的异步推送。回调临时中断时，主服务仍可通过持久化渠道流水查单补偿。 */
@Service
public class CallbackDeliveryService {
    private static final Logger log = LoggerFactory.getLogger(CallbackDeliveryService.class);
    private final ThreadPoolTaskScheduler scheduler;
    private final RestClient client;

    public CallbackDeliveryService(ThreadPoolTaskScheduler scheduler, RestClient.Builder builder,
                                   @Value("${callback.base-url}") String callbackBase) {
        this.scheduler = scheduler;
        var http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(3));
        http.setReadTimeout(Duration.ofSeconds(10));
        this.client = builder.baseUrl(callbackBase).requestFactory(http).build();
    }

    public void schedule(String channel, Map<String, Object> signed, FaultControlService.Mode mode) {
        if (mode == FaultControlService.Mode.DROP_CALLBACK) return;
        Map<String, Object> body = new LinkedHashMap<>(signed);
        if (mode == FaultControlService.Mode.TAMPER_SIGNATURE) {
            String signature = (String) body.get("sign");
            body.put("sign", (signature.startsWith("A") ? "B" : "A") + signature.substring(1));
        }
        String trace = MDC.get(TraceIdFilter.MDC_KEY);
        Instant due = Instant.now().plusSeconds(1);
        int attempts = mode == FaultControlService.Mode.DUPLICATE_CALLBACK ? 5 : 1;
        for (int i = 0; i < attempts; i++) {
            scheduler.schedule(() -> {
                try {
                    client.post().uri("/api/v1/pay/callback/{channel}", channel)
                            .headers(h -> { if (trace != null) h.set(TraceIdFilter.HEADER, trace); })
                            .body(body).retrieve().toBodilessEntity();
                } catch (RestClientException e) {
                    log.warn("模拟回调未获成功应答 channel={} mode={} traceId={} error={}",
                            channel, mode, trace, e.getClass().getSimpleName());
                }
            }, due);
        }
    }
}
