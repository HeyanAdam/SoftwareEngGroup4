package com.group4.kaoyan.platform.realtime.cluster;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.platform.realtime.config.RealtimeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * {@link RealtimeClusterBroadcaster} 的 Redis Pub/Sub 实现。
 *
 * <p>投递语义仍是"最多一次"：对端实例没订阅就收不到，和单机版一样靠"先落库 + 前端 REST 拉取"兜底，
 * 不提供重放。要重放得走聊天那条 Redis Stream 链路，不要往这里加。</p>
 */
@Slf4j
@RequiredArgsConstructor
public class RedisRealtimeBroadcaster implements RealtimeClusterBroadcaster {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final RealtimeProperties properties;
    private final RealtimeClusterNode node;

    @Override
    public void broadcast(Long userId, String payloadJson) {
        if (userId == null || payloadJson == null || payloadJson.isBlank()) {
            return;
        }
        String frame;
        try {
            frame = objectMapper.writeValueAsString(
                    new RealtimeClusterPush(node.id(), userId, payloadJson));
        } catch (JsonProcessingException e) {
            log.warn("广播帧序列化失败 userId={}", userId, e);
            return;
        }
        try {
            redisTemplate.convertAndSend(properties.getClusterChannel(), frame);
        } catch (RuntimeException e) {
            // 只影响对端实例的实时性，不能把 Redis 抖动回抛成业务推送失败
            log.warn("跨实例广播失败 userId={} channel={}：{}",
                    userId, properties.getClusterChannel(), e.getMessage());
        }
    }
}
