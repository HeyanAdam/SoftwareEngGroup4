package com.group4.kaoyan.platform.realtime.cluster;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.platform.realtime.config.RealtimeProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 广播发送端单测：帧格式、频道、以及 Redis 故障不能回抛成业务异常。
 */
class RedisRealtimeBroadcasterTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RealtimeProperties properties = new RealtimeProperties();

    @Test
    @DisplayName("发出的帧带 origin/userId/payload，且能被监听端原样解析")
    void publishesParseableFrame() throws Exception {
        String payload = "{\"version\":1,\"type\":\"notification.created\"}";

        broadcaster("inst-a").broadcast(7L, payload);

        ArgumentCaptor<String> channel = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object> message = ArgumentCaptor.forClass(Object.class);
        verify(redis).convertAndSend(channel.capture(), message.capture());
        assertEquals(properties.getClusterChannel(), channel.getValue());

        RealtimeClusterPush push = mapper.readValue(
                String.valueOf(message.getValue()).getBytes(StandardCharsets.UTF_8),
                RealtimeClusterPush.class);
        assertEquals("inst-a", push.origin());
        assertEquals(7L, push.userId());
        assertEquals(payload, push.payload());
    }

    @Test
    @DisplayName("Redis 抛错只记日志：不能把抖动回抛成推送失败，落库已经成功了")
    void redisFailureIsSwallowed() {
        doThrow(new IllegalStateException("connection refused"))
                .when(redis).convertAndSend(anyString(), any());

        assertDoesNotThrow(() -> broadcaster("inst-a").broadcast(7L, "{}"));
    }

    @Test
    @DisplayName("空 userId 或空回包不广播")
    void emptyArgumentsAreSkipped() {
        RedisRealtimeBroadcaster broadcaster = broadcaster("inst-a");

        broadcaster.broadcast(null, "{}");
        broadcaster.broadcast(7L, null);
        broadcaster.broadcast(7L, " ");

        verify(redis, never()).convertAndSend(anyString(), any());
    }

    private RedisRealtimeBroadcaster broadcaster(String instanceId) {
        return new RedisRealtimeBroadcaster(
                redis, mapper, properties, new RealtimeClusterNode(instanceId));
    }
}
