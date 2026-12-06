package com.insure.platform.mock;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import com.insure.platform.common.TraceIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 模拟渠道的异步推送。回调临时中断时，主服务仍可通过持久化渠道流水查单补偿。 */
@Component
public class CallbackDelivery {
    private static final Logger log = LoggerFactory.getLogger(CallbackDelivery.class);
    private final ThreadPoolTaskScheduler scheduler;
    private final RestClient client;

    public CallbackDelivery(ThreadPoolTaskScheduler scheduler, RestClient.Builder builder,
                            @Value("${callback.base-url}") String callbackBase) {
        this.scheduler = scheduler;
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(3));
        http.setReadTimeout(Duration.ofSeconds(10));
        this.client = builder.baseUrl(callbackBase).requestFactory(http).build();
    }

    void schedule(String channel, Map<String, Object> signed, FaultControl.Mode mode) {
        if (mode == FaultControl.Mode.DROP_CALLBACK) return;
        Map<String, Object> body = new LinkedHashMap<>(signed);
        if (mode == FaultControl.Mode.TAMPER_SIGNATURE) {
            String signature = (String) body.get("sign");
            body.put("sign", (signature.startsWith("A") ? "B" : "A") + signature.substring(1));
        }
        String trace = MDC.get(TraceIdFilter.MDC_KEY);
        Instant due = Instant.now().plusSeconds(1);
        int attempts = mode == FaultControl.Mode.DUPLICATE_CALLBACK ? 5 : 1;
        // 五个任务共用同一报文和时刻，专门验证主服务的并发去重。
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

    @Configuration(proxyBeanMethods = false)
    static class SchedulerConfig {
        @Bean
        ThreadPoolTaskScheduler callbackScheduler() {
            ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
            scheduler.setPoolSize(5);
            scheduler.setThreadNamePrefix("mock-callback-");
            return scheduler;
        }
    }
}
