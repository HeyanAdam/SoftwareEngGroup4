package com.group4.kaoyan.platform.messaging;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.platform.dashboard.service.RabbitQueueMetricsService;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.GetResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 死信重放：从指定 DLQ 手动 basicGet，可靠发布回原主队列后才确认 DLQ 消息。
 * 发布未确认或不可路由时把原消息重新放回 DLQ，避免重放过程中丢消息。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeadLetterReplayService {

    public static final int DEFAULT_LIMIT = 100;
    public static final int MAX_LIMIT = 500;
    private static final long CONFIRM_TIMEOUT_SECONDS = 5;

    private final RabbitTemplate rabbitTemplate;

    public record ReplayResult(String queueKey,
                               int requested,
                               int replayed,
                               int failed,
                               String dlqQueue) {
    }

    public ReplayResult replay(String queueKey, Integer requestedLimit) {
        RabbitQueueMetricsService.QueueDefinition definition =
                RabbitQueueMetricsService.definition(queueKey)
                        .orElseThrow(() -> new BizException(ErrorCode.PARAM_INVALID, "未知队列：" + queueKey));
        int limit = normalizeLimit(requestedLimit);
        try {
            return rabbitTemplate.execute(channel -> {
                int replayed = 0;
                int failed = 0;
                for (int i = 0; i < limit; i++) {
                    GetResponse response = channel.basicGet(definition.dlqQueue(), false);
                    if (response == null) {
                        break;
                    }
                    long deliveryTag = response.getEnvelope().getDeliveryTag();
                    Message replayMessage = toReplayMessage(response);
                    try {
                        publishAndConfirm(definition, replayMessage);
                        channel.basicAck(deliveryTag, false);
                        replayed++;
                    } catch (Exception publishError) {
                        channel.basicNack(deliveryTag, false, true);
                        failed++;
                        log.error("死信重放失败，原消息已退回 DLQ queueKey={} messageId={}：{}",
                                queueKey,
                                replayMessage.getMessageProperties().getMessageId(),
                                publishError.getMessage());
                        // 当前队首消息仍不可投递时停止本批，避免在同一请求内重复抓取它。
                        break;
                    }
                }
                log.info("死信重放完成 queueKey={} requested={} replayed={} failed={}",
                        queueKey, limit, replayed, failed);
                return new ReplayResult(queueKey, limit, replayed, failed, definition.dlqQueue());
            });
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(503, "死信队列重放失败，请检查 RabbitMQ 状态");
        }
    }

    private void publishAndConfirm(RabbitQueueMetricsService.QueueDefinition definition,
                                   Message message) throws Exception {
        String messageId = message.getMessageProperties().getMessageId();
        CorrelationData correlation = new CorrelationData(
                messageId == null ? "replay-" + UUID.randomUUID() : messageId);
        rabbitTemplate.send(
                definition.exchange(),
                definition.routingKey(),
                message,
                correlation);
        CorrelationData.Confirm confirm = correlation.getFuture()
                .get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (confirm == null || !confirm.isAck()) {
            throw new IllegalStateException("broker 未确认：" + (confirm == null ? "超时" : confirm.getReason()));
        }
        if (correlation.getReturned() != null) {
            throw new IllegalStateException("主队列不可路由：" + correlation.getReturned().getReplyText());
        }
    }

    private static Message toReplayMessage(GetResponse response) {
        AMQP.BasicProperties source = response.getProps();
        MessageProperties target = new MessageProperties();
        target.setContentType(source.getContentType());
        target.setContentEncoding(source.getContentEncoding());
        target.setMessageId(source.getMessageId());
        target.setCorrelationId(source.getCorrelationId());
        target.setType(source.getType());
        target.setDeliveryMode(MessageDeliveryMode.PERSISTENT);

        Map<String, Object> sourceHeaders = source.getHeaders();
        Map<String, Object> headers = new LinkedHashMap<>(
                sourceHeaders == null ? 0 : sourceHeaders.size());
        if (sourceHeaders != null) {
            sourceHeaders.forEach((key, value) -> {
                if (!key.startsWith("x-death") && !key.startsWith("x-first-death")
                        && !key.startsWith("x-last-death")) {
                    headers.put(key, value);
                }
            });
        }
        target.setHeaders(headers);
        return new Message(response.getBody(), target);
    }

    private static int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "limit 只允许 1 到 " + MAX_LIMIT);
        }
        return limit;
    }
}
