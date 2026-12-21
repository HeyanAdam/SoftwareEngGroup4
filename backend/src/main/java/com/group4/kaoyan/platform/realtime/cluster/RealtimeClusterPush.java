package com.group4.kaoyan.platform.realtime.cluster;

/**
 * 广播帧。
 *
 * @param origin  发送实例标识，接收方用它过滤自环
 * @param userId  目标用户
 * @param payload 出站 JSON 原文；接收方不再反序列化业务结构，直接写回 WebSocket
 */
public record RealtimeClusterPush(String origin, Long userId, String payload) {
}
