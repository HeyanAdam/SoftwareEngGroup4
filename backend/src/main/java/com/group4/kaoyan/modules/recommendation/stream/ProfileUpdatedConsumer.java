package com.group4.kaoyan.modules.recommendation.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "kaoyan.realtime-recommendation.enabled",
        havingValue = "true",
        matchIfMissing = false)
public class ProfileUpdatedConsumer {

    private static final org.slf4j.Logger RECOMMENDATION =
            LoggerFactory.getLogger("recommendation");

    private final ObjectMapper objectMapper;
    private final RealtimeRecommendationService recommendationService;

    @KafkaListener(
            topics = "${kaoyan.realtime-recommendation.profile-topic:kaoyan.profile-updated.v1}",
            groupId = "${kaoyan.realtime-recommendation.consumer-group:kaoyan-realtime-recommendation}")
    public void consume(String payload) {
        long started = System.currentTimeMillis();
        try {
            ProfileUpdatedMessage message = parse(payload);
            if (message == null) {
                return;
            }
            int count = recommendationService.recommend(message);
            RECOMMENDATION.info("profile_updated consumed eventId={} userId={} kpId={} profileVersion={} "
                            + "recommendationCount={} latencyMs={}",
                    message.eventId(), message.userId(), message.knowledgePointId(),
                    message.profileVersion(), count, System.currentTimeMillis() - started);
        } catch (Exception e) {
            RECOMMENDATION.error("profile_updated 处理失败 payload={}", safe(payload), e);
            throw e;
        }
    }

    public ProfileUpdatedMessage parse(String payload) {
        try {
            return objectMapper.readValue(payload, ProfileUpdatedMessage.class);
        } catch (Exception e) {
            log.warn("无法解析 profile_updated 消息，将交给 Kafka DLT payload={}", safe(payload));
            throw new IllegalArgumentException("profile_updated 消息格式不正确", e);
        }
    }

    private static String safe(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 500 ? value.substring(0, 500) + "..." : value;
    }
}
