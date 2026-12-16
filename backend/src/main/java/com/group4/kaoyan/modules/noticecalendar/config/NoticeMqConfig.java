package com.group4.kaoyan.modules.noticecalendar.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 通知发布广播的 Rabbit 拓扑（只新增队列与绑定，复用现有 {@code kaoyan.direct} 交换机）。
 *
 * <p>队列持久化 + 死信：消费端异常时消息进 {@code kaoyan.notice.publish.dlq}，
 * 不会无限 requeue 把队列堵死；正文与业务数据都在 MySQL，重放靠 outbox，
 * 队列里丢一条不会丢通知。</p>
 */
@Configuration
public class NoticeMqConfig {

    public static final String NOTICE_PUBLISH_QUEUE = "kaoyan.notice.publish.queue";
    public static final String NOTICE_PUBLISH_ROUTING_KEY = "notice.publish";
    public static final String NOTICE_PUBLISH_DLQ = "kaoyan.notice.publish.dlq";
    public static final String NOTICE_PUBLISH_DLQ_ROUTING_KEY = "notice.publish.dead";

    @Bean
    public Queue noticePublishQueue() {
        return QueueBuilder.durable(NOTICE_PUBLISH_QUEUE)
                .withArgument("x-dead-letter-exchange", "kaoyan.dlx")
                .withArgument("x-dead-letter-routing-key", NOTICE_PUBLISH_DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue noticePublishDeadLetterQueue() {
        return QueueBuilder.durable(NOTICE_PUBLISH_DLQ).build();
    }

    @Bean
    public Binding noticePublishBinding(Queue noticePublishQueue,
                                        @Qualifier("kaoyanExchange") DirectExchange kaoyanExchange) {
        return BindingBuilder.bind(noticePublishQueue).to(kaoyanExchange)
                .with(NOTICE_PUBLISH_ROUTING_KEY);
    }

    @Bean
    public Binding noticePublishDeadLetterBinding(Queue noticePublishDeadLetterQueue,
                                                  @Qualifier("kaoyanDlxExchange") DirectExchange dlxExchange) {
        return BindingBuilder.bind(noticePublishDeadLetterQueue).to(dlxExchange)
                .with(NOTICE_PUBLISH_DLQ_ROUTING_KEY);
    }
}
