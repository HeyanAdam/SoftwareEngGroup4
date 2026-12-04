package com.group4.kaoyan.stream.sink;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.stream.model.UserLearningProfile;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class ProfileUpdatedKafkaSink implements AutoCloseable {

    private final String bootstrapServers;
    private final String topic;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private KafkaProducer<String, String> producer;

    public ProfileUpdatedKafkaSink(String bootstrapServers, String topic) {
        this.bootstrapServers = bootstrapServers;
        this.topic = topic;
    }

    public void open() {
        Properties properties = new Properties();
        properties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        properties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        properties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        properties.put(ProducerConfig.ACKS_CONFIG, "all");
        properties.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true");
        properties.put(ProducerConfig.RETRIES_CONFIG, "10");
        producer = new KafkaProducer<>(properties);
    }

    public void publish(UserLearningProfile profile) {
        if (producer == null) {
            open();
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("eventId", eventId(profile));
            payload.put("userId", profile.getUserId());
            payload.put("subjectCode", profile.getSubjectCode());
            payload.put("knowledgePointId", profile.getKnowledgePointId());
            payload.put("profileVersion", profile.getProfileVersion());
            payload.put("updatedAt", Instant.ofEpochMilli(profile.getLastActiveAt())
                    .atOffset(ZoneOffset.ofHours(8))
                    .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            payload.put("lastMessageId", profile.getLastMessageId());
            payload.put("recommendationTrigger", profile.isRecommendationTrigger());
            producer.send(new ProducerRecord<>(
                    topic,
                    String.valueOf(profile.getUserId()),
                    objectMapper.writeValueAsString(payload))).get(5, TimeUnit.SECONDS);
            producer.flush();
        } catch (Exception e) {
            throw new IllegalStateException("发布 profile.updated 失败", e);
        }
    }

    private static String eventId(UserLearningProfile profile) {
        String seed = profile.getUserId() + ":" + profile.getKnowledgePointId()
                + ":profile:" + profile.getProfileVersion();
        return "profile-" + UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void close() {
        if (producer != null) {
            producer.flush();
            producer.close();
            producer = null;
        }
    }
}
