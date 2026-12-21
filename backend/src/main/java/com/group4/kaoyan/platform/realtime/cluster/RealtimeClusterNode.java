package com.group4.kaoyan.platform.realtime.cluster;

import java.net.InetAddress;
import java.util.UUID;

/**
 * 本进程在集群中的唯一标识，用于过滤自己发出的广播帧。
 *
 * <p>只取主机名不够：同机跑两个后端实例时主机名相同，自环过滤会把对端实例当成自己，
 * 跨实例推送被静默丢掉。所以补一段启动随机后缀。</p>
 *
 * <p>标识做成注入的值对象而不是静态常量，这样单机集成测试可以在同一 JVM 里造出两个"实例"。</p>
 */
public final class RealtimeClusterNode {

    private final String instanceId;

    public RealtimeClusterNode(String instanceId) {
        if (instanceId == null || instanceId.isBlank()) {
            throw new IllegalArgumentException("instanceId 不能为空");
        }
        this.instanceId = instanceId;
    }

    /** 按"主机名 + 启动随机后缀"生成一个新标识。 */
    public static RealtimeClusterNode local() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "unknown";
        }
        return new RealtimeClusterNode(
                host + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
    }

    public String id() {
        return instanceId;
    }

    /** 帧是不是本进程发出去的（自己发的就不用再投一遍）。 */
    public boolean isSelf(String origin) {
        return instanceId.equals(origin);
    }
}
