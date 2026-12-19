package com.group4.kaoyan.platform.messaging;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.platform.dashboard.service.RabbitQueueMetricsService;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Envelope;
import com.rabbitmq.client.GetResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.ChannelCallback;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeadLetterReplayServiceTest {

    private RabbitTemplate rabbitTemplate;
    private Channel channel;
    private DeadLetterReplayService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        rabbitTemplate = mock(RabbitTemplate.class);
        channel = mock(Channel.class);
        service = new DeadLetterReplayService(rabbitTemplate);
        doAnswer(invocation -> {
            ChannelCallback<?> callback = invocation.getArgument(0);
            return callback.doInRabbit(channel);
        }).when(rabbitTemplate).execute(any(ChannelCallback.class));
    }

    @Test
    void replayedMessageIsConfirmedAckedAndDeathHeadersAreRemoved() throws Exception {
        when(channel.basicGet(RabbitQueueMetricsService.definitions().get(0).dlqQueue(), false))
                .thenReturn(response(), (GetResponse) null);
        confirmPublishedMessage(true);

        DeadLetterReplayService.ReplayResult result = service.replay("doc-parse", 20);

        assertEquals(1, result.replayed());
        assertEquals(0, result.failed());
        verify(channel).basicAck(11L, false);

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(rabbitTemplate).send(
                anyString(),
                anyString(),
                messageCaptor.capture(),
                any(CorrelationData.class));
        Map<String, Object> headers = messageCaptor.getValue().getMessageProperties().getHeaders();
        assertEquals("java.lang.String", headers.get("__TypeId__"));
        assertFalse(headers.containsKey("x-death"));
        assertEquals("message-1", messageCaptor.getValue().getMessageProperties().getMessageId());
    }

    @Test
    void unconfirmedReplayReturnsMessageToDeadLetterQueue() throws Exception {
        when(channel.basicGet(RabbitQueueMetricsService.definitions().get(0).dlqQueue(), false))
                .thenReturn(response());
        confirmPublishedMessage(false);

        DeadLetterReplayService.ReplayResult result = service.replay("doc-parse", 20);

        assertEquals(0, result.replayed());
        assertEquals(1, result.failed());
        verify(channel).basicNack(11L, false, true);
    }

    @Test
    void unknownQueueKeyIsRejectedBeforeUsingBroker() {
        BizException error = assertThrows(BizException.class,
                () -> service.replay("not-a-queue", 20));
        assertEquals(10000, error.getCode());
    }

    private void confirmPublishedMessage(boolean ack) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(
                    ack, ack ? null : "nack"));
            return null;
        }).when(rabbitTemplate).send(
                anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    private static GetResponse response() {
        AMQP.BasicProperties properties = new AMQP.BasicProperties.Builder()
                .contentType("application/json")
                .messageId("message-1")
                .headers(Map.of(
                        "__TypeId__", "java.lang.String",
                        "x-death", java.util.List.of("dead-letter")))
                .build();
        return new GetResponse(
                new Envelope(11L, false, RabbitQueueMetricsService.definitions().get(0).dlqQueue(), ""),
                properties,
                "{\"docId\":1}".getBytes(StandardCharsets.UTF_8),
                0);
    }
}
