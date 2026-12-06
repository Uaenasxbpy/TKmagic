package com.insure.platform.mock.config;

import com.insure.platform.common.crypto.ChannelSignatureService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.security.GeneralSecurityException;

/** 渠道侧配置：仅加载银行/渠道私钥、商户公钥与京东密钥，隔离于商户私钥。 */
@Configuration
@PropertySource("classpath:payment-channel-keys.properties")
public class MockConfiguration {

    @Bean
    public ChannelSignatureService channelSignatureService(
            @Value("${mock.channel.bank-private}") String bankPrivate,
            @Value("${mock.channel.merchant-public}") String merchantPublic,
            @Value("${mock.channel.jd-key}") String jdKey) throws GeneralSecurityException {
        return ChannelSignatureService.forChannel(bankPrivate, merchantPublic, jdKey);
    }

    @Bean
    public ThreadPoolTaskScheduler callbackScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(5);
        scheduler.setThreadNamePrefix("mock-callback-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        return scheduler;
    }
}
