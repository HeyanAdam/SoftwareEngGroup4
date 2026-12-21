package com.group4.kaoyan.platform.realtime.cluster;

/**
 * 跨实例广播端口：把一条已序列化的出站回包转交给其它后端实例的在线连接。
 *
 * <p>调用方先投完本机注册表再广播，所以广播不可用（Redis 抖动、未开启）时
 * 最多退化成"只有本实例的用户收到"，不会影响本机投递，也不会影响落库。</p>
 */
public interface RealtimeClusterBroadcaster {

    /**
     * @param userId      目标用户
     * @param payloadJson 已按 {@code RealtimeMessageWriter} 拼好的出站 JSON 原文
     */
    void broadcast(Long userId, String payloadJson);
}
