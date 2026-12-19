package com.group4.kaoyan.common.config;

import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Kafka 消费失败治理：业务异常最多重试 3 次，仍失败则写入原主题的 {@code .DLT}。
 * DLT 保留原分区，便于按业务 key 追踪和重放；正常成功后仍由 record ack 提交 offset。
 */
@Configuration
public class KafkaReliabilityConfig {

    public static final long RETRY_INTERVAL_MILLIS = 1_000L;
    public static final long MAX_RETRY_ATTEMPTS = 3L;

    @Bean
    public CommonErrorHandler kafkaCommonErrorHandler(KafkaTemplate<?, ?> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, error) -> new TopicPartition(record.topic() + ".DLT", record.partition()));
        DefaultErrorHandler handler = new DefaultErrorHandler(
                recoverer,
                new FixedBackOff(RETRY_INTERVAL_MILLIS, MAX_RETRY_ATTEMPTS));
        handler.setCommitRecovered(true);
        return handler;
    }
}
