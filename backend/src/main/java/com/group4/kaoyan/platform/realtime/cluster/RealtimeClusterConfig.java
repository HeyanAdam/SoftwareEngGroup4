package com.group4.kaoyan.platform.realtime.cluster;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.platform.realtime.config.RealtimeProperties;
import com.group4.kaoyan.platform.realtime.delivery.RealtimeDeliveryService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * 多实例广播的装配点，整体由 {@code kaoyan.realtime.cluster-enabled} 控制，默认关闭。
 *
 * <p>关闭时这里两个 bean 都不存在：{@code RealtimeDeliveryService} 注入到的
 * {@code Optional<RealtimeClusterBroadcaster>} 为空，退化成原来的单机行为，
 * 不产生任何 Redis 调用。</p>
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "kaoyan.realtime", name = "cluster-enabled", havingValue = "true")
public class RealtimeClusterConfig {

    @Bean
    public RealtimeClusterNode realtimeClusterNode() {
        return RealtimeClusterNode.local();
    }

    @Bean
    public RealtimeClusterBroadcaster realtimeClusterBroadcaster(StringRedisTemplate redisTemplate,
                                                                ObjectMapper objectMapper,
                                                                RealtimeProperties properties,
                                                                RealtimeClusterNode node) {
        return new RedisRealtimeBroadcaster(redisTemplate, objectMapper, properties, node);
    }

    /** 订阅端和容器绑在一起，避免"广播开着但没人订阅"这种只通一半的配置。 */
    @Bean
    public RedisMessageListenerContainer realtimeClusterListenerContainer(
            RedisConnectionFactory connectionFactory,
            RealtimeDeliveryService delivery,
            ObjectMapper objectMapper,
            RealtimeProperties properties,
            RealtimeClusterNode node) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(new RealtimeClusterListener(delivery, objectMapper, node),
                new ChannelTopic(properties.getClusterChannel()));
        return container;
    }
}
