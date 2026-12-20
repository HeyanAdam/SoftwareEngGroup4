package com.group4.kaoyan.modules.search.sync;

import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.service.SearchIndexService;
import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import com.group4.kaoyan.platform.messaging.service.ConsumeLogService;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;

// [精读] 所属任务：全文检索（索引同步事件消费者）。
// [精读] 文件定位：@RabbitListener 监听 SEARCH_INDEX_QUEUE；先写 ConsumeLog 做 messageId 幂等（DONE 直接 ack，IN_FLIGHT 跳过）；handle 分发给 SearchIndexService 的同步/删除/重建方法。
// [精读] 重试策略：失败最多重试 3 次，投递到延迟重试队列（DLX_EXCHANGE + SEARCH_RETRY_ROUTING_KEY），超限标记死信并 basicReject；投递重试消息失败则 basicNack requeue。
// [精读] 答辩要点：搜索索引最终一致——业务事务成功即返回，索引同步异步追平；同步失败不会回滚业务数据。
/**
 * 搜索索引消费者：messageId 幂等；失败前 3 次进延迟重试队列，超限 reject 进死信。
 * 同步失败只影响索引，不回滚已成功的业务数据；重试成功后索引自然追平。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SearchIndexSyncConsumer {

    private static final String CONSUMER_NAME = "search-index-sync-consumer";
    private static final int MAX_RETRY = 3;

    private final ConsumeLogService consumeLogService;
    private final SearchIndexService indexService;
    private final RabbitTemplate rabbitTemplate;

    // [精读] 消费主流程：幂等检查 → handle(event) 写 ES → 成功记日志并 ack；失败记日志后按 retryCount 决定投递重试队列或进死信。
    @RabbitListener(queues = RabbitTopologyConfig.SEARCH_INDEX_QUEUE)
    public void consume(SearchSyncEvent event, Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        String messageId = message.getMessageProperties().getMessageId();
        if (messageId == null || messageId.isBlank()) {
            messageId = "search-" + (event == null ? "unknown" : event.eventType())
                    + "-" + (event == null ? "" : event.docId());
        }
        String bizKey = event == null ? "SEARCH:unknown" : bizKey(event);

        ConsumeLogService.Begin begin = consumeLogService.begin(messageId, CONSUMER_NAME, bizKey);
        if (begin.decision() == ConsumeLogService.Decision.DONE) {
            log.info("搜索索引事件已处理过，直接确认 messageId={}", messageId);
            channel.basicAck(deliveryTag, false);
            return;
        }
        if (begin.decision() == ConsumeLogService.Decision.IN_FLIGHT) {
            log.warn("搜索索引事件正在被其他实例处理，跳过 messageId={}", messageId);
            channel.basicAck(deliveryTag, false);
            return;
        }

        try {
            handle(event);
            consumeLogService.succeed(begin.logId());
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            String reason = brief(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            log.error("搜索索引同步失败 messageId={} event={}：{}", messageId, event, reason, e);
            consumeLogService.fail(begin.logId(), reason);
            int retry = begin.retryCount() + 1;
            final String retryMessageId = messageId;
            if (retry <= MAX_RETRY) {
                try {
                    rabbitTemplate.convertAndSend(RabbitTopologyConfig.DLX_EXCHANGE,
                            RabbitTopologyConfig.SEARCH_RETRY_ROUTING_KEY, event,
                            msg -> {
                                msg.getMessageProperties().setMessageId(retryMessageId);
                                msg.getMessageProperties().setContentType("application/json");
                                return msg;
                            });
                    channel.basicAck(deliveryTag, false);
                } catch (Exception publishError) {
                    log.warn("搜索重试消息投递失败，立即 requeue：{}", publishError.getMessage());
                    channel.basicNack(deliveryTag, false, true);
                }
            } else {
                consumeLogService.deadLetter(begin.logId(), reason);
                channel.basicReject(deliveryTag, false);
            }
        }
    }

    // [精读] 事件分发：按 eventType 调 SearchIndexService 对应方法；未知事件类型抛异常进入重试/死信流程。
    private void handle(SearchSyncEvent event) {
        if (event == null || event.eventType() == null) {
            throw new IllegalArgumentException("搜索事件为空");
        }
        switch (event.eventType()) {
            case SearchConstants.EVENT_MATERIAL_UPSERT -> indexService.syncMaterialDoc(event.docId());
            case SearchConstants.EVENT_MATERIAL_DELETE -> indexService.deleteMaterialDoc(event.docId());
            case SearchConstants.EVENT_QUESTION_UPSERT -> indexService.syncQuestion(event.questionId());
            case SearchConstants.EVENT_QUESTION_DELETE -> indexService.deleteQuestion(event.questionId());
            case SearchConstants.EVENT_REINDEX_REQUESTED -> indexService.reindex(
                    new ReindexRequest(event.target(), null, null, event.kbId()));
            default -> throw new IllegalArgumentException("未知搜索事件：" + event.eventType());
        }
    }

    private static String bizKey(SearchSyncEvent event) {
        return switch (event.eventType()) {
            case SearchConstants.EVENT_MATERIAL_UPSERT, SearchConstants.EVENT_MATERIAL_DELETE ->
                    "MATERIAL:" + event.docId();
            case SearchConstants.EVENT_QUESTION_UPSERT, SearchConstants.EVENT_QUESTION_DELETE ->
                    "QUESTION:" + event.questionId();
            default -> "REINDEX:" + event.target();
        };
    }

    private static String brief(String text) {
        return text.length() <= 1000 ? text : text.substring(0, 1000);
    }
}
