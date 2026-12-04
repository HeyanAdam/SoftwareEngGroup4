package com.group4.kaoyan.modules.learning.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.constant.LearningStreamTopics;
import com.group4.kaoyan.modules.learning.dto.LearningStreamContext;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.entity.StreamEventOutbox;
import com.group4.kaoyan.modules.learning.mapper.StreamEventOutboxMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 将学习事件写入独立 Kafka Outbox。调用方必须与 learning_event 处于同一事务。
 */
@Service
@RequiredArgsConstructor
public class LearningStreamEventPublisher {

    private final StreamEventOutboxMapper outboxMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final ObjectMapper objectMapper;
    private final Clock studyClock;

    public void publish(LearningEvent event, LearningStreamContext context) {
        LearningStreamContext safe = context == null ? LearningStreamContext.empty() : context;
        KnowledgePoint point = event.getKnowledgePointId() == null
                ? null : knowledgePointMapper.selectById(event.getKnowledgePointId());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId(event, safe));
        payload.put("userId", event.getUserId());
        payload.put("sessionId", safe.sessionId());
        payload.put("eventType", event.getEventType());
        payload.put("occurredAt", event.getOccurredAt()
                .atZone(studyClock.getZone())
                .toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        payload.put("subjectCode", firstNonBlank(
                safe.subjectCode(), point == null ? null : subjectCode(point.getSubject())));
        payload.put("knowledgePointId", event.getKnowledgePointId());
        payload.put("messageId", event.getMessageId());
        payload.put("resourceType", firstNonBlank(safe.resourceType(), event.getSourceType()));
        payload.put("resourceId", safe.resourceId() != null ? safe.resourceId() : event.getSourceId());
        payload.put("durationMs", safe.durationMs());
        payload.put("metadata", metadata(event, safe));

        LocalDateTime now = LocalDateTime.now(studyClock);
        StreamEventOutbox outbox = new StreamEventOutbox();
        outbox.setEventId(String.valueOf(payload.get("eventId")));
        outbox.setTopic(LearningStreamTopics.LEARNING_EVENTS);
        outbox.setPartitionKey(String.valueOf(event.getUserId()));
        outbox.setMessageType("LEARNING_EVENT");
        outbox.setStatus("PENDING");
        outbox.setRetryCount(0);
        outbox.setCreateTime(now);
        outbox.setUpdateTime(now);
        try {
            outbox.setPayloadJson(objectMapper.writeValueAsString(payload));
            outboxMapper.insert(outbox);
        } catch (DataIntegrityViolationException e) {
            // 同一业务事件的唯一键已经存在，说明 Outbox 已可靠落库。
        } catch (Exception e) {
            throw new IllegalStateException("学习事件 Outbox 序列化失败", e);
        }
    }

    private Map<String, Object> metadata(LearningEvent event, LearningStreamContext context) {
        Map<String, Object> metadata = new LinkedHashMap<>(context.metadata());
        metadata.put("sourceType", event.getSourceType());
        metadata.put("sourceId", event.getSourceId());
        metadata.put("idempotencyKey", event.getIdempotencyKey());
        if (event.getIntent() != null) {
            metadata.put("intent", event.getIntent());
        }
        if (event.getConfidence() != null) {
            metadata.put("confidence", event.getConfidence());
        }
        if (event.getValue() != null) {
            metadata.put("value", event.getValue());
        }
        return metadata;
    }

    private String eventId(LearningEvent event, LearningStreamContext context) {
        if (context.clientEventId() != null && !context.clientEventId().isBlank()) {
            return context.clientEventId().trim();
        }
        String seed = event.getIdempotencyKey() == null
                ? event.getUserId() + ":" + event.getEventType() + ":" + event.getOccurredAt()
                : event.getIdempotencyKey();
        return "evt-" + UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    static String subjectCode(String subject) {
        if (subject == null || subject.isBlank()) {
            return null;
        }
        if (subject.contains("数学一") || subject.equalsIgnoreCase("MATH1")) {
            return "MATH1";
        }
        return subject.trim().toUpperCase();
    }

    private static String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }
}
