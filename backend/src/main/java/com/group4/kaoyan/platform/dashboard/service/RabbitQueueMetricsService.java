package com.group4.kaoyan.platform.dashboard.service;

import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 五个 RabbitMQ 业务队列与死信指标。
 *
 * <p>只用 Spring {@code RabbitAdmin#getQueueInfo} 在服务端读取，前端永远不直连 RabbitMQ，
 * 管理端口与账号密码不会出现在浏览器侧。</p>
 *
 * <p>主队列读取 ready / consumerCount，死信队列读取 ready。原有
 * {@code docParse*} 汇总字段继续保留，新增 {@code queues} 供大屏逐队列展示。</p>
 *
 * <p>队列不存在、broker 不可用或任何 AMQP 异常：返回 {@code up=false} 与全 0 安全值，
 * 由上层把 {@code rabbitmq} 置为 DOWN；不重试、不缓存异常、不记录管理密码。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RabbitQueueMetricsService {

    /** 主队列名。 */
    public static final String MAIN_QUEUE = RabbitTopologyConfig.DOC_PARSE_QUEUE;

    /** 死信队列名。 */
    public static final String DLQ_QUEUE = RabbitTopologyConfig.DLQ_QUEUE;

    private static final List<QueueDefinition> DEFINITIONS = List.of(
            new QueueDefinition(
                    "doc-parse", "文档解析",
                    RabbitTopologyConfig.DOC_PARSE_QUEUE,
                    RabbitTopologyConfig.EXCHANGE,
                    RabbitTopologyConfig.DOC_PARSE_ROUTING_KEY,
                    RabbitTopologyConfig.DLQ_QUEUE),
            new QueueDefinition(
                    "chat-answer", "聊天回答",
                    RabbitTopologyConfig.CHAT_ANSWER_QUEUE,
                    RabbitTopologyConfig.EXCHANGE,
                    RabbitTopologyConfig.CHAT_ANSWER_ROUTING_KEY,
                    RabbitTopologyConfig.CHAT_DLQ),
            new QueueDefinition(
                    "image-question", "图片识别",
                    RabbitTopologyConfig.IMAGE_QUESTION_QUEUE,
                    RabbitTopologyConfig.EXCHANGE,
                    RabbitTopologyConfig.IMAGE_QUESTION_ROUTING_KEY,
                    RabbitTopologyConfig.IMAGE_QUESTION_DLQ),
            new QueueDefinition(
                    "interview-analyze", "复试分析",
                    RabbitTopologyConfig.INTERVIEW_ANALYZE_QUEUE,
                    RabbitTopologyConfig.EXCHANGE,
                    RabbitTopologyConfig.INTERVIEW_ANALYZE_ROUTING_KEY,
                    RabbitTopologyConfig.INTERVIEW_ANALYZE_DLQ),
            new QueueDefinition(
                    "search-index", "搜索同步",
                    RabbitTopologyConfig.SEARCH_INDEX_QUEUE,
                    RabbitTopologyConfig.EXCHANGE,
                    RabbitTopologyConfig.SEARCH_INDEX_ROUTING_KEY,
                    RabbitTopologyConfig.SEARCH_DLQ)
    );

    /** RabbitAdmin 由 Spring Boot 的 RabbitAutoConfiguration 提供；不可用时降级。 */
    private final ObjectProvider<RabbitAdmin> rabbitAdminProvider;

    /** 可重放队列的静态定义；DLQ 只允许重放到对应主队列。 */
    public record QueueDefinition(String key,
                                  String label,
                                  String mainQueue,
                                  String exchange,
                                  String routingKey,
                                  String dlqQueue) {
    }

    /** 单个逻辑队列快照。 */
    public record QueueSnapshot(String key,
                                String label,
                                String mainQueue,
                                String dlqQueue,
                                long ready,
                                long consumers,
                                long deadLetters) {
    }

    /** 五个逻辑队列的指标快照。 */
    public record QueueMetrics(boolean up,
                               long docParseReady,
                               long docParseConsumers,
                               long docParseDlq,
                               List<QueueSnapshot> queues) {

        /** 兼容既有调用与测试的三字段构造。 */
        public QueueMetrics(boolean up,
                            long docParseReady,
                            long docParseConsumers,
                            long docParseDlq) {
            this(up, docParseReady, docParseConsumers, docParseDlq,
                    up ? List.of(new QueueSnapshot(
                            "doc-parse", "文档解析",
                            MAIN_QUEUE, DLQ_QUEUE,
                            docParseReady, docParseConsumers, docParseDlq)) : zeroSnapshots());
        }

        /** 查询失败的安全值：up=false、全部 0。 */
        public static QueueMetrics down() {
            return new QueueMetrics(false, 0L, 0L, 0L, zeroSnapshots());
        }
    }

    public static List<QueueDefinition> definitions() {
        return DEFINITIONS;
    }

    public static Optional<QueueDefinition> definition(String key) {
        return DEFINITIONS.stream().filter(item -> item.key().equals(key)).findFirst();
    }

    /** 读取全部五个主队列与死信队列指标。 */
    public QueueMetrics probe() {
        RabbitAdmin rabbitAdmin = rabbitAdminProvider.getIfAvailable();
        if (rabbitAdmin == null) {
            log.warn("RabbitAdmin 不可用，队列指标跳过（rabbitmq 判定 DOWN）");
            return QueueMetrics.down();
        }
        try {
            List<QueueSnapshot> snapshots = new ArrayList<>(DEFINITIONS.size());
            for (QueueDefinition definition : DEFINITIONS) {
                QueueInformation main = rabbitAdmin.getQueueInfo(definition.mainQueue());
                QueueInformation dlq = rabbitAdmin.getQueueInfo(definition.dlqQueue());
                if (main == null || dlq == null) {
                    log.warn("队列不存在或不可读，队列指标跳过：key={} main={} dlq={}",
                            definition.key(), main != null, dlq != null);
                    return QueueMetrics.down();
                }
                snapshots.add(new QueueSnapshot(
                        definition.key(),
                        definition.label(),
                        definition.mainQueue(),
                        definition.dlqQueue(),
                        nonNegative(main.getMessageCount()),
                        nonNegative(main.getConsumerCount()),
                        nonNegative(dlq.getMessageCount())));
            }
            QueueSnapshot doc = snapshots.get(0);
            return new QueueMetrics(
                    true,
                    doc.ready(),
                    doc.consumers(),
                    doc.deadLetters(),
                    List.copyOf(snapshots));
        } catch (Exception e) {
            // 只记异常摘要，AMQP 异常可能带 broker 地址，不做全量堆栈输出
            log.warn("RabbitMQ 队列指标读取失败，判定 DOWN：{}", e.getMessage());
            return QueueMetrics.down();
        }
    }

    private static long nonNegative(long value) {
        return Math.max(value, 0L);
    }

    private static List<QueueSnapshot> zeroSnapshots() {
        return DEFINITIONS.stream()
                .map(item -> new QueueSnapshot(
                        item.key(), item.label(), item.mainQueue(), item.dlqQueue(),
                        0L, 0L, 0L))
                .toList();
    }
}
