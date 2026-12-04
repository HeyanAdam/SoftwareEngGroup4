package com.group4.kaoyan.stream.sink;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.stream.model.UserLearningProfile;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.streaming.api.functions.sink.RichSinkFunction;
import redis.clients.jedis.Jedis;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 先写 Redis，再写 MySQL，最后发布 profile.updated。
 * 任何一步失败都会抛异常触发 Checkpoint 重放；写入依靠版本和唯一键幂等。
 */
public class RedisProfileSink extends RichSinkFunction<UserLearningProfile> {

    private static final String UPSERT = "INSERT INTO realtime_user_profile "
            + "(user_id, subject_code, knowledge_point_id, mastery_score, confusion_score, "
            + "question_count_5m, wrong_count_30m, correct_rate_7d, recommendation_click_rate, "
            + "last_active_at, profile_version, create_time, update_time) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW()) "
            + "ON DUPLICATE KEY UPDATE "
            + "mastery_score=IF(VALUES(profile_version)>=profile_version,VALUES(mastery_score),mastery_score), "
            + "confusion_score=IF(VALUES(profile_version)>=profile_version,VALUES(confusion_score),confusion_score), "
            + "question_count_5m=IF(VALUES(profile_version)>=profile_version,VALUES(question_count_5m),question_count_5m), "
            + "wrong_count_30m=IF(VALUES(profile_version)>=profile_version,VALUES(wrong_count_30m),wrong_count_30m), "
            + "correct_rate_7d=IF(VALUES(profile_version)>=profile_version,VALUES(correct_rate_7d),correct_rate_7d), "
            + "recommendation_click_rate=IF(VALUES(profile_version)>=profile_version,VALUES(recommendation_click_rate),recommendation_click_rate), "
            + "last_active_at=IF(VALUES(profile_version)>=profile_version,VALUES(last_active_at),last_active_at), "
            + "profile_version=GREATEST(profile_version,VALUES(profile_version)), update_time=NOW()";

    private final String redisHost;
    private final int redisPort;
    private final String redisPassword;
    private final int redisTtlSeconds;
    private final String jdbcUrl;
    private final String dbUser;
    private final String dbPassword;
    private final String kafkaBootstrap;
    private final String profileTopic;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private transient Jedis jedis;
    private transient Connection connection;
    private transient ProfileUpdatedKafkaSink profileKafkaSink;

    public RedisProfileSink(String redisHost, int redisPort, String redisPassword,
                            int redisTtlSeconds, String jdbcUrl, String dbUser, String dbPassword,
                            String kafkaBootstrap, String profileTopic) {
        this.redisHost = redisHost;
        this.redisPort = redisPort;
        this.redisPassword = redisPassword;
        this.redisTtlSeconds = redisTtlSeconds;
        this.jdbcUrl = jdbcUrl;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
        this.kafkaBootstrap = kafkaBootstrap;
        this.profileTopic = profileTopic;
    }

    @Override
    public void open(Configuration parameters) throws Exception {
        connectRedis();
        connection = DriverManager.getConnection(jdbcUrl, dbUser, dbPassword);
        profileKafkaSink = new ProfileUpdatedKafkaSink(kafkaBootstrap, profileTopic);
        profileKafkaSink.open();
    }

    @Override
    public void invoke(UserLearningProfile profile, Context context) {
        withRetry(() -> redis(profile));
        withRetry(() -> mysql(profile));
        withRetry(() -> profileKafkaSink.publish(profile));
    }

    private void redis(UserLearningProfile profile) throws Exception {
        if (jedis == null || !jedis.isConnected()) {
            connectRedis();
        }
        String key = "learning:profile:" + profile.getUserId() + ":"
                + profile.getSubjectCode() + ":" + profile.getKnowledgePointId();
        String existing = jedis.get(key);
        if (existing != null) {
            try {
                UserLearningProfile previous = objectMapper.readValue(existing, UserLearningProfile.class);
                if (previous.getProfileVersion() > profile.getProfileVersion()) {
                    return;
                }
            } catch (Exception ignored) {
                // 损坏的缓存由本次有效画像覆盖。
            }
        }
        jedis.setex(key, redisTtlSeconds, objectMapper.writeValueAsString(redisPayload(profile)));
    }

    private Map<String, Object> redisPayload(UserLearningProfile profile) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", profile.getUserId());
        payload.put("subjectCode", profile.getSubjectCode());
        payload.put("knowledgePointId", profile.getKnowledgePointId());
        payload.put("masteryScore", profile.getMasteryScore());
        payload.put("confusionScore", profile.getConfusionScore());
        payload.put("questionCount5m", profile.getQuestionCount5m());
        payload.put("wrongCount30m", profile.getWrongCount30m());
        payload.put("correctRate7d", profile.getCorrectRate7d());
        payload.put("recommendationClickRate", profile.getRecommendationClickRate());
        payload.put("lastActiveAt", Instant.ofEpochMilli(profile.getLastActiveAt())
                .atOffset(ZoneOffset.ofHours(8))
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        payload.put("profileVersion", profile.getProfileVersion());
        payload.put("lastMessageId", profile.getLastMessageId());
        return payload;
    }

    private void mysql(UserLearningProfile profile) throws Exception {
        if (connection == null || connection.isClosed()) {
            connection = DriverManager.getConnection(jdbcUrl, dbUser, dbPassword);
        }
        try (PreparedStatement statement = connection.prepareStatement(UPSERT)) {
            statement.setLong(1, profile.getUserId());
            statement.setString(2, profile.getSubjectCode());
            statement.setLong(3, profile.getKnowledgePointId());
            statement.setDouble(4, profile.getMasteryScore());
            statement.setDouble(5, profile.getConfusionScore());
            statement.setInt(6, profile.getQuestionCount5m());
            statement.setInt(7, profile.getWrongCount30m());
            statement.setDouble(8, profile.getCorrectRate7d());
            statement.setDouble(9, profile.getRecommendationClickRate());
            statement.setTimestamp(10, new java.sql.Timestamp(profile.getLastActiveAt()));
            statement.setInt(11, profile.getProfileVersion());
            statement.executeUpdate();
        }
    }

    private void connectRedis() {
        jedis = new Jedis(redisHost, redisPort, 5_000, 5_000);
        if (redisPassword != null && !redisPassword.isBlank()) {
            jedis.auth(redisPassword);
        }
        jedis.ping();
    }

    private static void withRetry(CheckedRunnable action) {
        RuntimeException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                action.run();
                return;
            } catch (Exception e) {
                last = new RuntimeException(e);
                try {
                    Thread.sleep(200L << attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("画像落库重试被中断", interrupted);
                }
            }
        }
        throw last == null ? new IllegalStateException("画像落库失败") : last;
    }

    @Override
    public void close() throws Exception {
        if (profileKafkaSink != null) {
            profileKafkaSink.close();
        }
        if (connection != null) {
            connection.close();
        }
        if (jedis != null) {
            jedis.close();
        }
    }

    @FunctionalInterface
    private interface CheckedRunnable {
        void run() throws Exception;
    }
}
