package com.group4.kaoyan.platform.realtime.cluster;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.platform.realtime.config.RealtimeProperties;
import com.group4.kaoyan.platform.realtime.delivery.RealtimeDeliveryService;
import com.group4.kaoyan.platform.realtime.delivery.RealtimeOutboundMessage;
import com.group4.kaoyan.platform.realtime.protocol.RealtimeMessageWriter;
import com.group4.kaoyan.platform.realtime.protocol.RealtimeProtocol;
import com.group4.kaoyan.platform.realtime.session.RealtimeConnectionRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 两个实例经真实 Redis 的广播往返：跨实例必达、本机不翻倍。
 *
 * <p>需要本地 Redis，所以默认不跑（与 {@code MqIntegrationTest} 同一口径）。执行方式：</p>
 * <pre>
 * docker run -d --name kaoyan-tmp-redis -p 6399:6379 redis:7-alpine
 * mvn test -Dtest=RealtimeClusterRoundTripTest -Dkaoyan.test.redis=true -Dkaoyan.test.redis.port=6399
 * </pre>
 *
 * <p>两个"实例"必须用各自的 {@link RealtimeClusterNode} 标识，因为自环过滤是按标识判等的。</p>
 */
@EnabledIfSystemProperty(named = "kaoyan.test.redis", matches = "true")
class RealtimeClusterRoundTripTest {

    /** 暖机用户：先确认两边的订阅都活了，再对真实用户做一次性断言。 */
    private static final long PROBE_USER = 990_001L;
    private static final long TARGET_USER = 7L;

    private final ObjectMapper mapper = new ObjectMapper();
    private final RealtimeProperties properties = new RealtimeProperties();

    @Test
    @DisplayName("A 实例推一条通知：A 的连接收到一次，B 实例的连接也收到一次")
    void pushReachesConnectionsOnBothInstances() throws Exception {
        RedisConnectionFactory factory = connectionFactory();
        String channel = "realtime:test:" + System.nanoTime();
        properties.setClusterChannel(channel);

        Peer a = new Peer(factory, channel, "inst-a");
        Peer b = new Peer(factory, channel, "inst-b");
        a.registerTarget();
        b.registerTarget();
        a.container.start();
        b.container.start();
        try {
            awaitBothSubscribed(a, b);

            int local = a.delivery.pushToUser(TARGET_USER, RealtimeOutboundMessage.of(
                    RealtimeProtocol.TYPE_NOTIFICATION_CREATED, "r-1", Map.of("id", 99)));

            assertEquals(1, local, "本机投递数只算自己的连接");
            assertTrue(a.arrived.await(5, TimeUnit.SECONDS), "A 实例的连接应收到");
            assertTrue(b.arrived.await(5, TimeUnit.SECONDS), "B 实例的连接应经 Redis 收到");

            Thread.sleep(500);
            assertEquals(1, a.target.size(), "自环过滤失效会让 A 收到两遍");
            assertEquals(1, b.target.size());
            assertEquals(a.target.peek(), b.target.peek(), "对端应收到原文，而不是重新序列化的副本");
        } finally {
            a.container.destroy();
            b.container.destroy();
            ((LettuceConnectionFactory) factory).destroy();
        }
    }

    /** Pub/Sub 订阅是异步建立的；对暖机用户的广播只有两边都订上才会同时收到。 */
    private void awaitBothSubscribed(Peer a, Peer b) throws Exception {
        a.probeRegister();
        b.probeRegister();
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            RealtimeOutboundMessage probe = RealtimeOutboundMessage.of(
                    RealtimeProtocol.TYPE_PONG, "probe", Map.of());
            a.delivery.pushToUser(PROBE_USER, probe);
            if (a.probeArrived.await(300, TimeUnit.MILLISECONDS)
                    && b.probeArrived.await(300, TimeUnit.MILLISECONDS)) {
                return;
            }
        }
        throw new AssertionError("两个订阅端在 5 秒内没有同时上线，检查本地 Redis 是否可用");
    }

    private RedisConnectionFactory connectionFactory() {
        LettuceConnectionFactory factory = new LettuceConnectionFactory(
                System.getProperty("kaoyan.test.redis.host", "127.0.0.1"),
                Integer.getInteger("kaoyan.test.redis.port", 6379));
        factory.afterPropertiesSet();
        return factory;
    }

    /** 一个"实例"：自己的注册表、自己的广播发送端、自己的订阅容器。 */
    private class Peer {

        final RealtimeConnectionRegistry registry = new RealtimeConnectionRegistry(3);
        final RealtimeDeliveryService delivery;
        final RedisMessageListenerContainer container;

        final ConcurrentLinkedQueue<String> target = new ConcurrentLinkedQueue<>();
        final CountDownLatch arrived = new CountDownLatch(1);
        final CountDownLatch probeArrived = new CountDownLatch(1);

        Peer(RedisConnectionFactory factory, String channel, String instanceId) {
            StringRedisTemplate template = new StringRedisTemplate(factory);
            RealtimeClusterNode node = new RealtimeClusterNode(instanceId);
            delivery = new RealtimeDeliveryService(registry, new RealtimeMessageWriter(mapper),
                    Optional.of(new RedisRealtimeBroadcaster(template, mapper, properties, node)));
            container = new RedisMessageListenerContainer();
            container.setConnectionFactory(factory);
            container.addMessageListener(
                    new RealtimeClusterListener(delivery, mapper, node), new ChannelTopic(channel));
            // 生产里这步由 Spring 的 InitializingBean 回调做；手动装配要自己调，否则 start() 时订阅端还不存在
            container.afterPropertiesSet();
        }

        void registerTarget() throws Exception {
            registry.register(TARGET_USER, session("target", target, arrived), List.of("chat"));
        }

        void probeRegister() throws Exception {
            ConcurrentLinkedQueue<String> sink = new ConcurrentLinkedQueue<>();
            registry.register(PROBE_USER, session("probe", sink, probeArrived), List.of("chat"));
        }

        private WebSocketSession session(String name,
                                         ConcurrentLinkedQueue<String> sink,
                                         CountDownLatch latch) throws Exception {
            WebSocketSession session = mock(WebSocketSession.class);
            when(session.getId()).thenReturn(name);
            when(session.isOpen()).thenReturn(true);
            doAnswer(invocation -> {
                sink.add(((TextMessage) invocation.getArgument(0)).getPayload());
                latch.countDown();
                return null;
            }).when(session).sendMessage(any(TextMessage.class));
            return session;
        }
    }
}
