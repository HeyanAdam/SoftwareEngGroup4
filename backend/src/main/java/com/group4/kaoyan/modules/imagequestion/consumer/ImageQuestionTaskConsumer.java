package com.group4.kaoyan.modules.imagequestion.consumer;

import com.group4.kaoyan.modules.imagequestion.dto.ImageQuestionTaskMessage;
import com.group4.kaoyan.modules.imagequestion.service.ImageQuestionTaskHandler;
import com.group4.kaoyan.modules.imagequestion.service.ImageQuestionTaskService;
import com.group4.kaoyan.platform.ai.vision.QuestionVisionClient;
import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import com.group4.kaoyan.platform.messaging.service.ConsumeLogService;
import com.group4.kaoyan.platform.messaging.service.RabbitRetryPublisher;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 图片识别消费者。
 *
 * <p>幂等由 {@code sys_message_consume_log} 保证（messageId + consumerName）。
 * 失败分两类处理：可重试的按退避 requeue；不可重试的（如图片无法识别）
 * 直接置 FAILED 并 reject 进死信，避免无意义重试把队列打满。</p>
 *
 * <p>不读 {@code StpUtil}：用户身份全部来自任务载荷。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ImageQuestionTaskConsumer {

    private static final String CONSUMER_NAME = "image-question-consumer";
    private static final int MAX_RETRY = 5;

    private final ConsumeLogService consumeLogService;
    private final ImageQuestionTaskHandler handler;
    private final ImageQuestionTaskService taskService;
    private final RabbitRetryPublisher retryPublisher;

    @RabbitListener(queues = RabbitTopologyConfig.IMAGE_QUESTION_QUEUE)
    public void consume(ImageQuestionTaskMessage task, Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        Long taskId = task == null ? null : task.getTaskId();
        if (taskId == null) {
            log.warn("图片题消息缺少 taskId，直接丢弃 messageId={}",
                    message.getMessageProperties().getMessageId());
            channel.basicReject(deliveryTag, false);
            return;
        }
        String messageId = message.getMessageProperties().getMessageId();
        if (messageId == null || messageId.isBlank()) {
            messageId = "image-question-" + taskId;
        }
        String bizKey = "IMAGE_QUESTION:" + taskId;

        ConsumeLogService.Begin begin = consumeLogService.begin(messageId, CONSUMER_NAME, bizKey);
        if (begin.decision() == ConsumeLogService.Decision.DONE) {
            log.info("图片题消息已处理过，直接确认 taskId={}", taskId);
            channel.basicAck(deliveryTag, false);
            return;
        }
        if (begin.decision() == ConsumeLogService.Decision.IN_FLIGHT) {
            log.warn("图片题消息正在被其他实例处理，跳过 taskId={}", taskId);
            channel.basicAck(deliveryTag, false);
            return;
        }

        try {
            handler.handle(taskId);
            consumeLogService.succeed(begin.logId());
            channel.basicAck(deliveryTag, false);
        } catch (QuestionVisionClient.VisionException e) {
            onFailure(begin, channel, deliveryTag, task, messageId, e.getMessage(), e.isRetryable(), e);
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            onFailure(begin, channel, deliveryTag, task, messageId, reason, true, e);
        }
    }

    private void onFailure(ConsumeLogService.Begin begin, Channel channel, long deliveryTag,
                           ImageQuestionTaskMessage task, String messageId,
                           String rawReason, boolean retryable, Exception error)
            throws IOException {
        Long taskId = task.getTaskId();
        String reason = brief(rawReason);
        log.error("图片题任务失败 taskId={} retryable={}：{}", taskId, retryable, reason, error);
        consumeLogService.fail(begin.logId(), reason);
        int retry = begin.retryCount() + 1;
        boolean canRetry = retryable && retry < MAX_RETRY;
        if (canRetry) {
            taskService.markRetry(taskId, reason);
            try {
                retryPublisher.publish(
                        RabbitTopologyConfig.DLX_EXCHANGE,
                        RabbitTopologyConfig.IMAGE_QUESTION_RETRY_ROUTING_KEY,
                        task,
                        messageId);
                channel.basicAck(deliveryTag, false);
            } catch (Exception publishError) {
                log.warn("图片题重试消息投递失败，保留原消息等待重投：{}", publishError.getMessage());
                channel.basicNack(deliveryTag, false, true);
            }
            return;
        }
        taskService.markFailed(taskId, reason, false);
        consumeLogService.deadLetter(begin.logId(), reason);
        channel.basicReject(deliveryTag, false);
    }

    private static String brief(String text) {
        if (text == null) {
            return "识别失败";
        }
        return text.length() <= 1000 ? text : text.substring(0, 1000);
    }
}
