/**
 * 跨实例广播：把 {@code RealtimeDeliveryService} 的本机投递扩到所有后端实例。
 *
 * <p>链路是"本机注册表先投 → Redis Pub/Sub 广播 → 对端实例只投自己的连接"，
 * 用帧里的 origin 过滤自环。业务模块一律只依赖 {@code RealtimeDeliveryPort}，
 * 所以这里加实现不需要动通知、推荐、学习计划任何一处调用。</p>
 *
 * <p>投递语义仍是"最多一次"：对端没订阅就收不到，可靠性来源依旧是先落库 + 前端 REST 拉取。
 * 聊天 token 流不参与广播（命令本来就落在持有连接的实例上）。
 * 开关 {@code kaoyan.realtime.cluster-enabled} 默认关闭。</p>
 */
package com.group4.kaoyan.platform.realtime.cluster;
