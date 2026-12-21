package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.learning.event.WrongAnswerRecordedEvent;
import com.group4.kaoyan.modules.recommendation.engine.RecommendationEngine;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RealtimeRecommendationService {

    private final RealtimeProfileRepository profileRepository;
    private final KnowledgePointMapper knowledgePointMapper;
    private final RecommendationEngine recommendationEngine;
    private final RecommendationService recommendationService;
    private final StringRedisTemplate redisTemplate;
    private final RealtimeAiFallbackScheduler aiFallbackScheduler;

    @Value("${kaoyan.realtime-recommendation.throttle-seconds:30}")
    private long throttleSeconds;

    @Value("${kaoyan.realtime-recommendation.max-items:3}")
    private int maxItems;

    public int recommend(ProfileUpdatedMessage message) {
        if (!valid(message) || !message.recommendationTrigger()) {
            return 0;
        }
        RealtimeProfileView profile = profileRepository.load(message);
        if (profile == null || profile.userId() == null
                || !message.userId().equals(profile.userId())
                || !message.knowledgePointId().equals(profile.knowledgePointId())) {
            log.warn("实时画像缺失或身份不一致 userId={} kpId={}",
                    message.userId(), message.knowledgePointId());
            return 0;
        }
        KnowledgePoint point = knowledgePointMapper.selectById(message.knowledgePointId());
        if (point == null || (point.getStatus() != null && point.getStatus() != 1)) {
            return 0;
        }
        boolean allowAiFallback = profile.wrongCount30m() == null
                || profile.wrongCount30m() <= 0;
        return generateAndPush(message.userId(), point, profile,
                message.lastMessageId(), message.eventId(), allowAiFallback);
    }

    /**
     * 答题事务提交后的即时通道：直接使用“刚答错一道题”的画像生成变式题。
     *
     * <p>这条路径不等待 Kafka/Flink，直接从已发布题库检索同知识点备选题并推送，
     * 保证学生在练习页提交错误答案后马上能看到推荐；
     * 后续 Flink 画像事件仍会正常进入同一套规则、节流和去重逻辑。</p>
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int recommendFromWrong(WrongAnswerRecordedEvent event) {
        if (event == null) {
            return 0;
        }
        String throttleToken = event.attemptId() == null
                ? "wrong-immediate" : "wrong-" + event.attemptId();
        return recommendWrongFromBank(
                event.userId(), event.knowledgePointId(), event.occurredAt(), throttleToken);
    }

    /**
     * 错题本页面按需推荐历史错题的同知识点备选题。
     * 错题记录已经存在，不需要等待新的答错事务，也不能调用 AI 生成。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int recommendForWrongQuestion(Long userId, Long knowledgePointId, Long questionId) {
        if (questionId == null || questionId <= 0) {
            return 0;
        }
        return recommendWrongFromBank(
                userId, knowledgePointId, LocalDateTime.now(), "wrong-question-" + questionId);
    }

    private int recommendWrongFromBank(Long userId, Long knowledgePointId,
                                       LocalDateTime occurredAt, String throttleToken) {
        if (userId == null || knowledgePointId == null) {
            return 0;
        }
        KnowledgePoint point = knowledgePointMapper.selectById(knowledgePointId);
        if (point == null || (point.getStatus() != null && point.getStatus() != 1)) {
            return 0;
        }
        RealtimeProfileView profile = immediateWrongProfile(
                userId, knowledgePointId, occurredAt, point);
        // 错题场景只从已发布题库中推荐，不调用大模型生成题目。
        return generateAndPush(userId, point, profile, null, throttleToken, false);
    }

    private int generateAndPush(Long userId, KnowledgePoint point,
                                RealtimeProfileView profile, Long lastMessageId,
                                String throttleToken, boolean allowAiFallback) {
        if (!RealtimeRecommendationRules.highNeed(profile)) {
            return 0;
        }
        String throttleKey = "learning:recommendation:throttle:"
                + userId + ":" + point.getId();
        Boolean acquired;
        try {
            acquired = redisTemplate.opsForValue().setIfAbsent(
                    throttleKey, throttleToken, Duration.ofSeconds(throttleSeconds));
        } catch (Exception e) {
            log.warn("推荐节流Redis不可用，按规则继续执行 userId={} kpId={} err={}",
                    userId, point.getId(), e.getMessage());
            acquired = Boolean.TRUE;
        }
        if (!Boolean.TRUE.equals(acquired)) {
            return 0;
        }

        List<UserRecommendation> items = recommendationEngine.generateREALTIME(
                userId, point, profile, maxItems);
        if (items.isEmpty()) {
            boolean aiScheduled = allowAiFallback && aiFallbackScheduler.schedule(
                    userId, point, profile, lastMessageId);
            log.info("realtime recommendation has no bank candidate userId={} kpId={} "
                            + "aiFallbackScheduled={} wrongDriven={}",
                    userId, point.getId(), aiScheduled, !allowAiFallback);
            return 0;
        }
        List<UserRecommendation> persisted = recommendationService.saveAndPushRealtime(
                userId, point, profile, lastMessageId, items);
        log.info("realtime recommendation generated userId={} kpId={} profileVersion={} count={}",
                userId, point.getId(), profile.profileVersion(), persisted.size());
        return persisted.size();
    }

    private RealtimeProfileView immediateWrongProfile(Long userId, Long knowledgePointId,
                                                      LocalDateTime occurredAt,
                                                      KnowledgePoint point) {
        RealtimeProfileView cached = profileRepository.loadLatest(userId);
        LocalDateTime activeAt = occurredAt == null
                ? LocalDateTime.now() : occurredAt;
        boolean samePoint = cached != null
                && knowledgePointId.equals(cached.knowledgePointId())
                && cached.lastActiveAt() != null
                && !cached.lastActiveAt().isBefore(activeAt.minusMinutes(30));
        BigDecimal mastery = samePoint && cached.masteryScore() != null
                ? cached.masteryScore() : BigDecimal.ZERO;
        BigDecimal cachedConfusion = samePoint && cached.confusionScore() != null
                ? cached.confusionScore() : BigDecimal.ZERO;
        // 与 Flink ProfileScoring 的“首次答错 +0.25”保持一致。
        BigDecimal confusion = cachedConfusion.max(new BigDecimal("0.25"));
        int previousWrong = samePoint ? nvl(cached.wrongCount30m()) : 0;
        BigDecimal correctRate = samePoint && cached.correctRate7d() != null
                ? cached.correctRate7d() : BigDecimal.ZERO;
        BigDecimal clickRate = samePoint && cached.recommendationClickRate() != null
                ? cached.recommendationClickRate() : BigDecimal.ZERO;
        int version = samePoint && cached.profileVersion() != null
                ? cached.profileVersion() + 1 : 1;
        return new RealtimeProfileView(
                userId,
                subjectCode(point.getSubject()),
                point.getId(),
                mastery,
                confusion,
                0,
                previousWrong + 1,
                correctRate,
                clickRate,
                activeAt,
                version,
                null);
    }

    private static String subjectCode(String subject) {
        if (subject == null || subject.isBlank()) {
            return "UNKNOWN";
        }
        if (subject.contains("数学一") || "MATH1".equalsIgnoreCase(subject)) {
            return "MATH1";
        }
        if (subject.contains("408") || "CS408".equalsIgnoreCase(subject)) {
            return "CS408";
        }
        return subject.trim().toUpperCase();
    }

    private static int nvl(Integer value) {
        return value == null ? 0 : value;
    }

    private static boolean valid(ProfileUpdatedMessage message) {
        return message != null && message.userId() != null && message.knowledgePointId() != null
                && message.subjectCode() != null && !message.subjectCode().isBlank();
    }

}
