package com.group4.kaoyan.modules.recommendation.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;

@Slf4j
@Repository
@RequiredArgsConstructor
public class RealtimeProfileRepository {

    private final StringRedisTemplate redisTemplate;
    private final RealtimeProfileMapper profileMapper;
    private final ObjectMapper objectMapper;

    @Value("${kaoyan.realtime-recommendation.profile-key-prefix:learning:profile:}")
    private String keyPrefix;

    @Value("${kaoyan.realtime-recommendation.profile-ttl-seconds:2592000}")
    private long profileTtlSeconds;

    public String key(Long userId, String subjectCode, Long knowledgePointId) {
        return keyPrefix + userId + ":" + subjectCode + ":" + knowledgePointId;
    }

    public RealtimeProfileView load(ProfileUpdatedMessage message) {
        try {
            String json = redisTemplate.opsForValue().get(
                    key(message.userId(), message.subjectCode(), message.knowledgePointId()));
            if (json != null && !json.isBlank()) {
                return objectMapper.readValue(json, RealtimeProfileView.class);
            }
        } catch (Exception e) {
            log.warn("读取Redis实时画像失败，回退MySQL userId={} kpId={} err={}",
                    message.userId(), message.knowledgePointId(), e.getMessage());
        }
        return profileMapper.select(
                message.userId(), message.subjectCode(), message.knowledgePointId());
    }

    public void cache(RealtimeProfileView profile) {
        try {
            redisTemplate.opsForValue().set(
                    key(profile.userId(), profile.subjectCode(), profile.knowledgePointId()),
                    objectMapper.writeValueAsString(profile),
                    Duration.ofSeconds(profileTtlSeconds));
        } catch (Exception e) {
            log.warn("写回实时画像缓存失败 userId={} kpId={} err={}",
                    profile.userId(), profile.knowledgePointId(), e.getMessage());
        }
    }
}
