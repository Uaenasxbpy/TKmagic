package com.insure.platform.config.cache;

import java.nio.charset.StandardCharsets;

import com.insure.platform.config.service.ActiveConfigService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 各实例订阅同一频道，按消息中的产品编码失效本机缓存，保留可降级的快照。 */
@Configuration
@EnableScheduling
public class RedisSubscription {
    @Bean
    RedisMessageListenerContainer configEvictionListener(RedisConnectionFactory connections, ActiveConfigService active) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connections);
        container.addMessageListener((message, channel) ->
                active.invalidate(new String(message.getBody(), StandardCharsets.UTF_8)), new ChannelTopic(RedisConfigCache.CHANNEL));
        return container;
    }
}
