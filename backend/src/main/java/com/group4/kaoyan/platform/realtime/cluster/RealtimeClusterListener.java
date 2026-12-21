package com.group4.kaoyan.platform.realtime.cluster;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.platform.realtime.delivery.RealtimeDeliveryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;

import java.nio.charset.StandardCharsets;

/**
 * 收到对端实例的广播后，往本机注册表投递。
 *
 * <p>自环必须过滤：Redis Pub/Sub 把消息同样投递给发布者自己，不过滤的话本机每个用户都会收到两遍。
 * 这条路径在单实例下永远走"跳过"分支，所以多实例开关打开也不改变单机行为。</p>
 */
@Slf4j
@RequiredArgsConstructor
public class RealtimeClusterListener implements MessageListener {

    private final RealtimeDeliveryService delivery;
    private final ObjectMapper objectMapper;
    private final RealtimeClusterNode node;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        RealtimeClusterPush push;
        try {
            push = objectMapper.readValue(
                    new String(message.getBody(), StandardCharsets.UTF_8), RealtimeClusterPush.class);
        } catch (Exception e) {
            log.warn("跨实例广播帧无法解析，丢弃：{}", e.getMessage());
            return;
        }
        if (node.isSelf(push.origin())) {
            return;
        }
        if (push.userId() == null || push.payload() == null || push.payload().isBlank()) {
            log.warn("跨实例广播帧字段不完整，丢弃 origin={}", push.origin());
            return;
        }
        delivery.deliverLocal(push.userId(), push.payload());
    }
}
