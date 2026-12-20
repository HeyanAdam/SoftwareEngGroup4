package com.group4.kaoyan.common.config;

import com.group4.kaoyan.modules.learning.constant.LearningStreamTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Bean
    NewTopic learningEventsTopic(
            @Value("${kaoyan.realtime-recommendation.learning-topic:kaoyan.learning-events.v1}")
            String topic,
            @Value("${kaoyan.realtime-recommendation.topic-partitions:3}") int partitions) {
        return TopicBuilder.name(topic).partitions(partitions).replicas(1).build();
    }

    @Bean
    NewTopic learningEventsDeadLetterTopic(
            @Value("${kaoyan.realtime-recommendation.learning-topic:kaoyan.learning-events.v1}") String topic,
            @Value("${kaoyan.realtime-recommendation.topic-partitions:3}") int partitions) {
        return TopicBuilder.name(topic + ".DLT").partitions(partitions).replicas(1).build();
    }

    @Bean
    NewTopic profileUpdatedTopic(
            @Value("${kaoyan.realtime-recommendation.profile-topic:kaoyan.profile-updated.v1}")
            String topic,
            @Value("${kaoyan.realtime-recommendation.topic-partitions:3}") int partitions) {
        return TopicBuilder.name(topic).partitions(partitions).replicas(1).build();
    }

    @Bean
    NewTopic profileUpdatedDeadLetterTopic(
            @Value("${kaoyan.realtime-recommendation.profile-topic:kaoyan.profile-updated.v1}") String topic,
            @Value("${kaoyan.realtime-recommendation.topic-partitions:3}") int partitions) {
        return TopicBuilder.name(topic + ".DLT").partitions(partitions).replicas(1).build();
    }
}
