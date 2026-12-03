package com.group4.kaoyan.modules.learning.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.constant.LearningStreamTopics;
import com.group4.kaoyan.modules.learning.dto.LearningStreamContext;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.entity.StreamEventOutbox;
import com.group4.kaoyan.modules.learning.mapper.StreamEventOutboxMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class LearningStreamEventPublisherTest {

    @Test
    void writesStableKafkaPayloadAndSubjectCode() throws Exception {
        StreamEventOutboxMapper outboxMapper = mock(StreamEventOutboxMapper.class);
        KnowledgePointMapper pointMapper = mock(KnowledgePointMapper.class);
        KnowledgePoint point = new KnowledgePoint();
        point.setSubject("数学一");
        when(pointMapper.selectById(18L)).thenReturn(point);
        LocalDateTime now = LocalDateTime.of(2026, 12, 3, 10, 0);
        LearningStreamEventPublisher publisher = new LearningStreamEventPublisher(
                outboxMapper, pointMapper, new ObjectMapper(),
                Clock.fixed(now.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8)));

        LearningEvent event = new LearningEvent();
        event.setUserId(7L);
        event.setEventType("RECOMMENDATION_CLICKED");
        event.setSourceType("CLIENT");
        event.setKnowledgePointId(18L);
        event.setOccurredAt(now);
        event.setIdempotencyKey("CLIENT:evt-1");
        publisher.publish(event, new LearningStreamContext(
                "evt-1", "session-1", "MATH1", "RECOMMENDATION", 55L, 0L,
                Map.of("scene", "CHAT")));

        ArgumentCaptor<StreamEventOutbox> captor = ArgumentCaptor.forClass(StreamEventOutbox.class);
        verify(outboxMapper).insert(captor.capture());
        StreamEventOutbox row = captor.getValue();
        assertEquals(LearningStreamTopics.LEARNING_EVENTS, row.getTopic());
        assertEquals("7", row.getPartitionKey());
        JsonNode payload = new ObjectMapper().readTree(row.getPayloadJson());
        assertEquals("evt-1", payload.get("eventId").asText());
        assertEquals("MATH1", payload.get("subjectCode").asText());
        assertEquals(55L, payload.get("resourceId").asLong());
        assertTrue(payload.get("occurredAt").asText().endsWith("+08:00"));
    }
}
