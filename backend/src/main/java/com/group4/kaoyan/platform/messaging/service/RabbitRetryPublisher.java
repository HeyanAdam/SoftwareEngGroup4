package com.group4.kaoyan.platform.messaging.service;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * 延迟重试消息的可靠投递器。
 *
 * <p>业务消费者只有在 broker confirm 成功且消息未被 mandatory return 时才确认原消息；
 * 否则保留原消息 requeue，避免“业务失败消息已经进重试队列”的假成功。</p>
 */
@Service
@RequiredArgsConstructor
public class RabbitRetryPublisher {

    private static final long CONFIRM_TIMEOUT_SECONDS = 5;

    private final RabbitTemplate rabbitTemplate;

    public void publish(String exchange, String routingKey, Object payload, String messageId) {
        try {
            CorrelationData correlation = new CorrelationData(messageId);
            rabbitTemplate.convertAndSend(exchange, routingKey, payload, message -> {
                message.getMessageProperties().setMessageId(messageId);
                message.getMessageProperties().setContentType("application/json");
                return message;
            }, correlation);
            CorrelationData.Confirm confirm = correlation.getFuture()
                    .get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (confirm == null || !confirm.isAck()) {
                throw new IllegalStateException("重试消息 broker 未确认："
                        + (confirm == null ? "超时" : confirm.getReason()));
            }
            if (correlation.getReturned() != null) {
                throw new IllegalStateException("重试消息无可用队列："
                        + correlation.getReturned().getReplyText());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待重试消息确认时被中断", e);
        } catch (Exception e) {
            if (e instanceof IllegalStateException illegalStateException) {
                throw illegalStateException;
            }
            throw new IllegalStateException("投递重试消息失败", e);
        }
    }
}
