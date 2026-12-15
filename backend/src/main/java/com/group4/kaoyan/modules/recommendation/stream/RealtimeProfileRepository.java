package com.group4.kaoyan.modules.recommendation.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.time.OffsetDateTime;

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
                return parseRedisProfile(json);
            }
        } catch (Exception e) {
            log.warn("读取Redis实时画像失败，回退MySQL userId={} kpId={} err={}",
                    message.userId(), message.knowledgePointId(), e.getMessage());
        }
        return profileMapper.select(
                message.userId(), message.subjectCode(), message.knowledgePointId());
    }

    /**
     * 读取用户最近活跃画像。MySQL 投影不含 lastMessageId，因此优先用同一主键读取 Redis 快照。
     */
    public RealtimeProfileView loadLatest(Long userId) {
        if (userId == null) {
            return null;
        }
        RealtimeProfileView row = profileMapper.selectLatestByUser(userId);
        if (row == null) {
            return null;
        }
        try {
            String json = redisTemplate.opsForValue().get(
                    key(row.userId(), row.subjectCode(), row.knowledgePointId()));
            if (json != null && !json.isBlank()) {
                RealtimeProfileView cached = parseRedisProfile(json);
                if (cached != null && cached.profileVersion() != null
                        && row.profileVersion() != null
                        && cached.profileVersion() < row.profileVersion()) {
                    return row;
                }
                return cached;
            }
        } catch (Exception e) {
            log.warn("读取最新Redis实时画像失败，回退MySQL userId={} err={}", userId, e.getMessage());
        }
        return row;
    }

    /**
     * Flink Redis 快照的 lastActiveAt 带时区，而 MySQL 映射使用 LocalDateTime。
     * 在边界处显式归一化，避免正常画像因一个时间字段格式回退数据库。
     */
    private RealtimeProfileView parseRedisProfile(String json) throws Exception {
        ObjectNode node = (ObjectNode) objectMapper.readTree(json);
        if (node.path("lastActiveAt").isTextual()) {
            String value = node.path("lastActiveAt").asText();
            node.put("lastActiveAt", OffsetDateTime.parse(value).toLocalDateTime().toString());
        }
        return objectMapper.treeToValue(node, RealtimeProfileView.class);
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
