package com.group4.kaoyan.modules.interview.consumer;

import com.group4.kaoyan.modules.interview.dto.InterviewAnalyzeMessage;
import com.group4.kaoyan.modules.interview.service.InterviewAnalyzeException;
import com.group4.kaoyan.modules.interview.service.InterviewAnalyzeHandler;
import com.group4.kaoyan.modules.interview.service.InterviewSessionService;
import com.group4.kaoyan.platform.ai.transcribe.LocalTranscribeClient;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.messaging.service.ConsumeLogService;
import com.group4.kaoyan.platform.messaging.service.RabbitRetryPublisher;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 复试分析消费者：重复投递直接确认、可重试失败退避重投、重试耗尽或不可重试时
 * 收口 FAILED + fail_reason 并进死信（绝不无限重投把队列打满）。
 */
class InterviewAnalyzeConsumerTest {

    private static final long DELIVERY_TAG = 7L;
    private static final Long TASK_ID = 42L;
    private static final Long SESSION_ID = 10L;
    private static final Long LOG_ID = 99L;

    private ConsumeLogService consumeLogService;
    private InterviewAnalyzeHandler handler;
    private InterviewSessionService sessionService;
    private AsyncTaskMapper asyncTaskMapper;
    private RabbitRetryPublisher retryPublisher;
    private Channel channel;
    private InterviewAnalyzeConsumer consumer;

    @BeforeEach
    void setUp() {
        consumeLogService = mock(ConsumeLogService.class);
        handler = mock(InterviewAnalyzeHandler.class);
        sessionService = mock(InterviewSessionService.class);
        asyncTaskMapper = mock(AsyncTaskMapper.class);
        retryPublisher = mock(RabbitRetryPublisher.class);
        channel = mock(Channel.class);
        consumer = new InterviewAnalyzeConsumer(
                consumeLogService, handler, sessionService, asyncTaskMapper, retryPublisher);
    }

    private static Message message() {
        MessageProperties properties = new MessageProperties();
        properties.setDeliveryTag(DELIVERY_TAG);
        properties.setMessageId("msg-1");
        return new Message(new byte[0], properties);
    }

    private static InterviewAnalyzeMessage payload() {
        InterviewAnalyzeMessage task = new InterviewAnalyzeMessage();
        task.setTaskId(TASK_ID);
        task.setSessionId(SESSION_ID);
        return task;
    }

    private void begin(ConsumeLogService.Decision decision, int retryCount) {
        when(consumeLogService.begin(anyString(), anyString(), anyString()))
                .thenReturn(new ConsumeLogService.Begin(decision, LOG_ID, retryCount));
    }

    @Test
    void alreadyProcessedMessageShouldAckWithoutHandling() throws Exception {
        begin(ConsumeLogService.Decision.DONE, 0);

        consumer.consume(payload(), message(), channel);

        verify(handler, never()).handle(any());
        verify(channel).basicAck(DELIVERY_TAG, false);
    }

    @Test
    void inFlightMessageShouldAckWithoutHandling() throws Exception {
        begin(ConsumeLogService.Decision.IN_FLIGHT, 0);

        consumer.consume(payload(), message(), channel);

        verify(handler, never()).handle(any());
        verify(channel).basicAck(DELIVERY_TAG, false);
    }

    @Test
    void successfulHandlingShouldMarkSucceededAndAck() throws Exception {
        begin(ConsumeLogService.Decision.NEW, 0);

        consumer.consume(payload(), message(), channel);

        verify(handler).handle(TASK_ID);
        verify(consumeLogService).succeed(LOG_ID);
        verify(channel).basicAck(DELIVERY_TAG, false);
    }

    @Test
    void retryableFailureShouldScheduleRetryPublishDelayedMessageAndAckOriginal() throws Exception {
        begin(ConsumeLogService.Decision.NEW, 0);
        doThrow(new LocalTranscribeClient.TranscribeException("转写服务不可用", true))
                .when(handler).handle(TASK_ID);

        consumer.consume(payload(), message(), channel);

        verify(consumeLogService).fail(LOG_ID, "转写服务不可用");
        verify(asyncTaskMapper).scheduleRetry(eq(TASK_ID), eq("转写服务不可用"), any(LocalDateTime.class));
        verify(retryPublisher).publish(anyString(), eq("interview.analyze.retry"),
                any(InterviewAnalyzeMessage.class), eq("msg-1"));
        verify(channel).basicAck(DELIVERY_TAG, false);
        verify(sessionService, never()).markSessionFailed(any(), anyString());
        verify(consumeLogService, never()).deadLetter(any(), anyString());
    }

    @Test
    void unknownExceptionShouldBeTreatedAsRetryable() throws Exception {
        begin(ConsumeLogService.Decision.NEW, 0);
        doThrow(new IllegalStateException("boom")).when(handler).handle(TASK_ID);

        consumer.consume(payload(), message(), channel);

        verify(asyncTaskMapper).scheduleRetry(eq(TASK_ID), eq("boom"), any(LocalDateTime.class));
        verify(retryPublisher).publish(anyString(), eq("interview.analyze.retry"), any(), eq("msg-1"));
        verify(channel).basicAck(DELIVERY_TAG, false);
        verify(sessionService, never()).markSessionFailed(any(), anyString());
    }

    @Test
    void retryExhaustionShouldFailSessionAndDeadLetter() throws Exception {
        // retryCount=4 → 本次 retry=5，不再小于 MAX_RETRY(5)：停止重投，收口 FAILED
        begin(ConsumeLogService.Decision.NEW, 4);
        doThrow(new LocalTranscribeClient.TranscribeException("转写服务不可用", true))
                .when(handler).handle(TASK_ID);

        consumer.consume(payload(), message(), channel);

        verify(asyncTaskMapper, never()).scheduleRetry(any(), anyString(), any());
        verify(asyncTaskMapper).finish(eq(TASK_ID), eq(AsyncTask.STATUS_FAILED), any(), eq("转写服务不可用"));
        verify(sessionService).markSessionFailed(SESSION_ID, "转写服务不可用");
        verify(consumeLogService).deadLetter(LOG_ID, "转写服务不可用");
        verify(channel).basicReject(DELIVERY_TAG, false);
    }

    @Test
    void nonRetryableFailureShouldFailImmediately() throws Exception {
        begin(ConsumeLogService.Decision.NEW, 0);
        doThrow(new InterviewAnalyzeException("音频中未识别出有效语音，请重新录制", false))
                .when(handler).handle(TASK_ID);

        consumer.consume(payload(), message(), channel);

        verify(asyncTaskMapper, never()).scheduleRetry(any(), anyString(), any());
        verify(sessionService).markSessionFailed(SESSION_ID, "音频中未识别出有效语音，请重新录制");
        verify(consumeLogService).deadLetter(LOG_ID, "音频中未识别出有效语音，请重新录制");
        verify(channel).basicReject(DELIVERY_TAG, false);
    }

    @Test
    void overlongReasonShouldBeTruncatedTo500Chars() throws Exception {
        begin(ConsumeLogService.Decision.NEW, 4);
        doThrow(new InterviewAnalyzeException("x".repeat(600), true)).when(handler).handle(TASK_ID);

        consumer.consume(payload(), message(), channel);

        verify(sessionService).markSessionFailed(SESSION_ID, "x".repeat(500));
    }

    @Test
    void messageWithoutTaskIdShouldBeRejectedWithoutConsumeLog() throws Exception {
        InterviewAnalyzeMessage task = payload();
        task.setTaskId(null);

        consumer.consume(task, message(), channel);

        verify(consumeLogService, never()).begin(anyString(), anyString(), anyString());
        verify(handler, never()).handle(any());
        verify(channel).basicReject(DELIVERY_TAG, false);
    }
}
