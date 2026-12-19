package com.group4.kaoyan.modules.learning.service;

import com.group4.kaoyan.modules.learning.entity.StreamEventOutbox;
import com.group4.kaoyan.modules.learning.mapper.StreamEventOutboxMapper;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StreamEventOutboxJobTest {

    @Test
    void marksSentEventPublished() {
        StreamEventOutboxMapper mapper = mock(StreamEventOutboxMapper.class);
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(mapper.selectDue(any(), anyInt())).thenReturn(List.of(row(1)));
        when(mapper.claim(eq(1L), any())).thenReturn(1);
        when(kafka.send("topic", "7", "{}"))
                .thenReturn(CompletableFuture.completedFuture(null));
        StreamEventOutboxJob job = job(mapper, kafka, 3);

        job.publishBatch();

        verify(mapper).resetStuck(any(), any());
        verify(mapper).claim(eq(1L), any());
        verify(mapper).markPublished(eq(1L), any());
        verify(mapper, never()).markFailedAttempt(anyLong(), anyString(), anyInt(), any(), anyString(), any());
    }

    @Test
    void keepsFailedEventForRetryAndEventuallyFailsAtLimit() {
        StreamEventOutboxMapper mapper = mock(StreamEventOutboxMapper.class);
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(mapper.selectDue(any(), anyInt())).thenReturn(List.of(row(1)));
        when(mapper.claim(eq(1L), any())).thenReturn(1);
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("kafka down")));
        StreamEventOutboxJob job = job(mapper, kafka, 1);

        job.publishBatch();

        verify(mapper).markFailedAttempt(eq(1L), eq("FAILED"), eq(1),
                any(), contains("kafka down"), any());
        verify(mapper, never()).markPublished(anyLong(), any());
    }

    @Test
    void skipsEventClaimedByAnotherInstance() {
        StreamEventOutboxMapper mapper = mock(StreamEventOutboxMapper.class);
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(mapper.selectDue(any(), anyInt())).thenReturn(List.of(row(1)));
        when(mapper.claim(eq(1L), any())).thenReturn(0);

        job(mapper, kafka, 3).publishBatch();

        verifyNoInteractions(kafka);
        verify(mapper, never()).markPublished(anyLong(), any());
        verify(mapper, never()).markFailedAttempt(anyLong(), anyString(), anyInt(), any(), anyString(), any());
    }

    private StreamEventOutboxJob job(StreamEventOutboxMapper mapper,
                                     KafkaTemplate<String, String> kafka, int maxRetries) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 3, 10, 0);
        StreamEventOutboxJob job = new StreamEventOutboxJob(mapper, kafka,
                Clock.fixed(now.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8)));
        ReflectionTestUtils.setField(job, "batchSize", 20);
        ReflectionTestUtils.setField(job, "sendTimeoutSeconds", 1L);
        ReflectionTestUtils.setField(job, "maxRetries", maxRetries);
        return job;
    }

    private StreamEventOutbox row(long id) {
        StreamEventOutbox row = new StreamEventOutbox();
        row.setId(id);
        row.setEventId("evt-1");
        row.setTopic("topic");
        row.setPartitionKey("7");
        row.setPayloadJson("{}");
        row.setRetryCount(0);
        return row;
    }
}
