package com.group4.kaoyan.modules.search.sync;

import com.group4.kaoyan.common.mybatis.EntityTimestamps;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import com.group4.kaoyan.platform.messaging.entity.MessageOutbox;
import com.group4.kaoyan.platform.messaging.mapper.OutboxMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

// [精读] 所属任务：全文检索（索引同步事件生产者）。
// [精读] 文件定位：被 DocumentAdminService / QuestionAdminService / KnowledgeService 在业务写库的同一本地事务中调用；不直接发 MQ，而是写 sys_message_outbox，由 Outbox 定时任务投递到 RabbitMQ。
// [精读] 方法：materialUpsert/materialDelete（资料文档）、questionUpsert/questionDelete（题目）、reindex（知识库/全量重建请求）；bizKey 以 MATERIAL:/QUESTION:/REINDEX: 开头，便于追踪与幂等。
// [精读] 易混：这里“写 outbox”而不是“发消息”是保证业务与事件同事务（业务回滚事件一起回滚）；真正的 RabbitMQ 交换机/路由键配置见 RabbitTopologyConfig。
/**
 * 搜索事件生产者：只写 sys_message_outbox，由 Outbox 定时任务统一投 RabbitMQ。
 *
 * <p>调用点必须和业务写库在同一个本地事务里，业务回滚时事件一起回滚；
 * 事件写失败会抛出异常，让业务事务一起回滚，不会出现“业务成功但索引永远不更新”。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchIndexSyncProducer {

    private final OutboxMapper outboxMapper;

    public void materialUpsert(Long docId) {
        publish(SearchConstants.EVENT_MATERIAL_UPSERT, "MATERIAL:" + docId,
                SearchSyncEvent.materialUpsert(docId));
    }

    public void materialDelete(Long docId) {
        publish(SearchConstants.EVENT_MATERIAL_DELETE, "MATERIAL:" + docId,
                SearchSyncEvent.materialDelete(docId));
    }

    public void questionUpsert(Long questionId) {
        publish(SearchConstants.EVENT_QUESTION_UPSERT, "QUESTION:" + questionId,
                SearchSyncEvent.questionUpsert(questionId));
    }

    public void questionDelete(Long questionId) {
        publish(SearchConstants.EVENT_QUESTION_DELETE, "QUESTION:" + questionId,
                SearchSyncEvent.questionDelete(questionId));
    }

    public void reindex(String target, Long kbId) {
        publish(SearchConstants.EVENT_REINDEX_REQUESTED, "REINDEX:" + target,
                SearchSyncEvent.reindex(target, kbId));
    }

    private void publish(String messageType, String bizKey, SearchSyncEvent payload) {
        MessageOutbox outbox = new MessageOutbox();
        outbox.setEventId(UUID.randomUUID().toString().replace("-", ""));
        outbox.setExchangeName(RabbitTopologyConfig.EXCHANGE);
        outbox.setRoutingKey(RabbitTopologyConfig.SEARCH_INDEX_ROUTING_KEY);
        outbox.setMessageType(messageType);
        outbox.setBizKey(bizKey);
        outbox.setPayloadJson(payload);
        outbox.setStatus(MessageOutbox.STATUS_PENDING);
        outbox.setRetryCount(0);
        EntityTimestamps.fillOnInsert(outbox);
        outboxMapper.insert(outbox);
        log.info("搜索索引事件已写入 outbox type={} bizKey={}", messageType, bizKey);
    }
}
