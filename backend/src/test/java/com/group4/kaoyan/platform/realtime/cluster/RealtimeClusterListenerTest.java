package com.group4.kaoyan.platform.realtime.cluster;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.platform.realtime.delivery.RealtimeDeliveryService;
import com.group4.kaoyan.platform.realtime.protocol.RealtimeMessageWriter;
import com.group4.kaoyan.platform.realtime.session.RealtimeConnectionRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 广播订阅端单测：自环过滤、对端消息落到本机连接、脏帧不炸。
 *
 * <p>自环那条最关键——单实例下所有帧都是自环，过滤失效等于全站推送翻倍，
 * 而这种翻倍在单机功能测试里根本看不出来。</p>
 */
class RealtimeClusterListenerTest {

    private static final byte[] CHANNEL = "realtime:push:broadcast".getBytes(StandardCharsets.UTF_8);

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("对端实例的广播：原文直接写给本机连接，不重新序列化")
    void remotePushLandsOnLocalConnection() throws Exception {
        Fixture fixture = new Fixture("inst-a");
        String payload = mapper.writeValueAsString(Map.of("version", 1, "type", "notification.created"));

        fixture.listener.onMessage(frame("inst-b", 7L, payload), null);

        ArgumentCaptor<TextMessage> sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(fixture.session).sendMessage(sent.capture());
        assertEquals(payload, sent.getValue().getPayload());
    }

    @Test
    @DisplayName("自己发的帧：直接丢弃，否则本机用户会收到两遍")
    void ownOriginIsSkipped() throws Exception {
        Fixture fixture = new Fixture("inst-a");

        fixture.listener.onMessage(frame("inst-a", 7L, "{\"type\":\"ack\"}"), null);

        verify(fixture.session, never()).sendMessage(any(TextMessage.class));
    }

    @Test
    @DisplayName("帧不是合法 JSON：只记日志，不把异常抛回 Redis 监听线程")
    void malformedFrameIsDropped() throws Exception {
        Fixture fixture = new Fixture("inst-a");

        assertDoesNotThrow(() -> fixture.listener.onMessage(
                new DefaultMessage(CHANNEL, "not-a-frame".getBytes(StandardCharsets.UTF_8)), null));

        verify(fixture.session, never()).sendMessage(any(TextMessage.class));
    }

    @Test
    @DisplayName("帧缺少 userId 或 payload：丢弃")
    void incompleteFrameIsDropped() throws Exception {
        Fixture fixture = new Fixture("inst-a");

        fixture.listener.onMessage(frame("inst-b", null, "{\"type\":\"ack\"}"), null);
        fixture.listener.onMessage(frame("inst-b", 7L, "  "), null);

        verify(fixture.session, never()).sendMessage(any(TextMessage.class));
    }

    private DefaultMessage frame(String origin, Long userId, String payload) throws Exception {
        return new DefaultMessage(CHANNEL,
                mapper.writeValueAsBytes(new RealtimeClusterPush(origin, userId, payload)));
    }

    /** 一个挂着单条在线连接的投递端 + 以指定实例标识订阅的监听器。 */
    private static class Fixture {
        final WebSocketSession session;
        final RealtimeClusterListener listener;

        Fixture(String instanceId) throws Exception {
            RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(3);
            session = mock(WebSocketSession.class);
            when(session.getId()).thenReturn("tab-1");
            when(session.isOpen()).thenReturn(true);
            registry.register(7L, session, List.of("chat"));
            RealtimeDeliveryService delivery = new RealtimeDeliveryService(
                    registry, new RealtimeMessageWriter(new ObjectMapper()), Optional.empty());
            listener = new RealtimeClusterListener(
                    delivery, new ObjectMapper(), new RealtimeClusterNode(instanceId));
        }
    }
}
