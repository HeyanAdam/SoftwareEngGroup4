package com.group4.kaoyan.platform.realtime.delivery;

import com.group4.kaoyan.platform.realtime.cluster.RealtimeClusterBroadcaster;
import com.group4.kaoyan.platform.realtime.protocol.RealtimeMessageWriter;
import com.group4.kaoyan.platform.realtime.session.RealtimeConnection;
import com.group4.kaoyan.platform.realtime.session.RealtimeConnectionRegistry;
import com.group4.kaoyan.platform.realtime.session.RealtimeSessionSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * {@link RealtimeDeliveryPort} 的实现：查注册表 → 序列化 → 逐条发送 → 按需跨实例广播。
 *
 * <p>发送失败（连接已断/写了一半）就立刻把这条连接从注册表摘掉，
 * 不指望 {@code afterConnectionClosed} 一定会来——那是最容易留下"幽灵 Session"的地方。</p>
 *
 * <p>广播由 {@code kaoyan.realtime.cluster-enabled} 决定，默认关闭时这里等同于单机实现。
 * 开启后只广播事件类消息：聊天 token 流的命令本来就落在持有连接的那台实例上，
 * 广播出去只会让每个 delta 多走一跳 Redis。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RealtimeDeliveryService implements RealtimeDeliveryPort {

    private final RealtimeConnectionRegistry registry;
    private final RealtimeMessageWriter writer;
    private final Optional<RealtimeClusterBroadcaster> broadcaster;

    @Override
    public int pushToUser(Long userId, RealtimeOutboundMessage message) {
        if (userId == null || message == null) {
            return 0;
        }
        String payload = writer.toJson(message.type(), message.requestId(), message.streamId(),
                message.sequence(), message.serverTime(), message.data());
        int delivered = deliverLocal(userId, payload);
        if (message.streamId() == null) {
            broadcaster.ifPresent(it -> it.broadcast(userId, payload));
        }
        return delivered;
    }

    /** 往本机注册表投递，返回送达的连接数；跨实例广播到达对端后走的也是这里。 */
    public int deliverLocal(Long userId, String payload) {
        int delivered = 0;
        for (RealtimeConnection connection : registry.connectionsOf(userId)) {
            if (RealtimeSessionSender.send(connection.session(), payload)) {
                delivered++;
            } else {
                registry.unregister(connection.userId(), connection.sessionId());
            }
        }
        return delivered;
    }

    @Override
    public boolean pushToConnection(Long userId, String connectionId, RealtimeOutboundMessage message) {
        if (userId == null || connectionId == null || message == null) {
            return false;
        }
        RealtimeConnection connection = registry.find(userId, connectionId);
        if (connection == null) {
            return false;
        }
        String payload = writer.toJson(message.type(), message.requestId(), message.streamId(),
                message.sequence(), message.serverTime(), message.data());
        if (RealtimeSessionSender.send(connection.session(), payload)) {
            return true;
        }
        registry.unregister(connection.userId(), connection.sessionId());
        return false;
    }
}
