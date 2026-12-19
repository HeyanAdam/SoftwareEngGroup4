package com.group4.kaoyan.modules.interview.consumer;

import com.group4.kaoyan.modules.interview.dto.InterviewAnalyzeMessage;
import com.group4.kaoyan.modules.interview.service.InterviewAnalyzeException;
import com.group4.kaoyan.modules.interview.service.InterviewAnalyzeHandler;
import com.group4.kaoyan.modules.interview.service.InterviewSessionService;
import com.group4.kaoyan.platform.ai.transcribe.LocalTranscribeClient;
import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.messaging.service.ConsumeLogService;
import com.group4.kaoyan.platform.messaging.service.RabbitRetryPublisher;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 复试分析消费者（照抄图片题消费者范式）。
 *
 * <p>幂等双保险：{@code sys_message_consume_log} 唯一键（messageId + consumerName）
 * + Handler 内 {@code markRunning} 条件 UPDATE。失败分两类：可重试的
 * scheduleRetry + nack requeue（重试队列 TTL 30 秒回投）；不可重试的
 * markFailed + 会话 FAILED + reject 进死信，避免无意义重试把队列打满。</p>
 *
 * <p>不读 {@code StpUtil}：用户身份全部来自消息与任务载荷。
 * 日志只记 sessionId/taskId/异常类型，不打印音频地址与转写内容。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterviewAnalyzeConsumer {

    private static final String CONSUMER_NAME = "interview-analyze-consumer";
    private static final int MAX_RETRY = 5;

    private final ConsumeLogService consumeLogService;
    private final InterviewAnalyzeHandler handler;
    private final InterviewSessionService sessionService;
    private final AsyncTaskMapper asyncTaskMapper;
    private final RabbitRetryPublisher retryPublisher;

    @RabbitListener(queues = RabbitTopologyConfig.INTERVIEW_ANALYZE_QUEUE)
    public void consume(InterviewAnalyzeMessage task, Message message, Channel channel)
            throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        Long taskId = task == null ? null : task.getTaskId();
        Long sessionId = task == null ? null : task.getSessionId();
        if (taskId == null) {
            log.warn("复试分析消息缺少 taskId，直接丢弃 messageId={}",
                    message.getMessageProperties().getMessageId());
            channel.basicReject(deliveryTag, false);
            return;
        }
        String messageId = message.getMessageProperties().getMessageId();
        if (messageId == null || messageId.isBlank()) {
            messageId = "interview-analyze-" + taskId;
        }
        String bizKey = InterviewSessionService.BIZ_KEY_PREFIX + taskId;

        ConsumeLogService.Begin begin = consumeLogService.begin(messageId, CONSUMER_NAME, bizKey);
        if (begin.decision() == ConsumeLogService.Decision.DONE) {
            log.info("复试分析消息已处理过，直接确认 taskId={}", taskId);
            channel.basicAck(deliveryTag, false);
            return;
        }
        if (begin.decision() == ConsumeLogService.Decision.IN_FLIGHT) {
            log.warn("复试分析消息正在被其他实例处理，跳过 taskId={}", taskId);
            channel.basicAck(deliveryTag, false);
            return;
        }

        try {
            handler.handle(taskId);
            consumeLogService.succeed(begin.logId());
            channel.basicAck(deliveryTag, false);
        } catch (InterviewAnalyzeException e) {
            onFailure(begin, channel, deliveryTag, task, messageId,
                    e.getMessage(), e.isRetryable(), e);
        } catch (LocalTranscribeClient.TranscribeException e) {
            onFailure(begin, channel, deliveryTag, task, messageId,
                    e.getMessage(), e.isRetryable(), e);
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            onFailure(begin, channel, deliveryTag, task, messageId, reason, true, e);
        }
    }

    private void onFailure(ConsumeLogService.Begin begin, Channel channel, long deliveryTag,
                           InterviewAnalyzeMessage task, String messageId,
                           String rawReason, boolean retryable,
                           Exception error) throws IOException {
        Long taskId = task.getTaskId();
        Long sessionId = task.getSessionId();
        String reason = brief(rawReason);
        log.error("复试分析任务失败 taskId={} sessionId={} retryable={} type={}",
                taskId, sessionId, retryable, error.getClass().getSimpleName(), error);
        consumeLogService.fail(begin.logId(), reason);
        int retry = begin.retryCount() + 1;
        boolean canRetry = retryable && retry < MAX_RETRY;
        if (canRetry) {
            asyncTaskMapper.scheduleRetry(taskId, reason, LocalDateTime.now().plusSeconds(30));
            try {
                retryPublisher.publish(
                        RabbitTopologyConfig.DLX_EXCHANGE,
                        RabbitTopologyConfig.INTERVIEW_ANALYZE_RETRY_ROUTING_KEY,
                        task,
                        messageId);
                channel.basicAck(deliveryTag, false);
            } catch (Exception publishError) {
                log.warn("复试分析重试消息投递失败，保留原消息等待重投：{}", publishError.getMessage());
                channel.basicNack(deliveryTag, false, true);
            }
            return;
        }
        Map<String, Object> result = Map.of("retryable", false);
        asyncTaskMapper.finish(taskId, AsyncTask.STATUS_FAILED, result, reason);
        // 会话同步收口 FAILED + fail_reason（截 500 字），前端轮询能看到失败原因
        sessionService.markSessionFailed(sessionId, reason);
        consumeLogService.deadLetter(begin.logId(), reason);
        channel.basicReject(deliveryTag, false);
    }

    private static String brief(String text) {
        if (text == null) {
            return "分析失败";
        }
        return text.length() <= 500 ? text : text.substring(0, 500);
    }
}
