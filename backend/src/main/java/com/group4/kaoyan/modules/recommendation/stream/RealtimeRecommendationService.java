package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.recommendation.engine.RecommendationEngine;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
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
        if (!highNeed(profile)) {
            return 0;
        }
        String throttleKey = "learning:recommendation:throttle:"
                + message.userId() + ":" + message.knowledgePointId();
        Boolean acquired;
        try {
            acquired = redisTemplate.opsForValue().setIfAbsent(
                    throttleKey, message.eventId(), Duration.ofSeconds(throttleSeconds));
        } catch (Exception e) {
            log.warn("推荐节流Redis不可用，按规则继续执行 userId={} kpId={} err={}",
                    message.userId(), message.knowledgePointId(), e.getMessage());
            acquired = Boolean.TRUE;
        }
        if (!Boolean.TRUE.equals(acquired)) {
            return 0;
        }

        List<UserRecommendation> items = recommendationEngine.generateREALTIME(
                message.userId(), point, profile, maxItems);
        if (items.isEmpty()) {
            return 0;
        }
        List<UserRecommendation> persisted = recommendationService.saveAndPushRealtime(
                message.userId(), point, profile, message.lastMessageId(), items);
        log.info("realtime recommendation generated userId={} kpId={} profileVersion={} count={}",
                message.userId(), message.knowledgePointId(), message.profileVersion(), persisted.size());
        return persisted.size();
    }

    private static boolean valid(ProfileUpdatedMessage message) {
        return message != null && message.userId() != null && message.knowledgePointId() != null
                && message.subjectCode() != null && !message.subjectCode().isBlank();
    }

    private static boolean highNeed(RealtimeProfileView profile) {
        BigDecimal confusion = profile.confusionScore() == null
                ? BigDecimal.ZERO : profile.confusionScore();
        int repeatedQuestions = profile.questionCount5m() == null ? 0 : profile.questionCount5m();
        int recentWrong = profile.wrongCount30m() == null ? 0 : profile.wrongCount30m();
        // 单次提问只更新画像，不立即推题；出现重复求助、错题或明显困惑后才触发。
        return repeatedQuestions >= 2
                || recentWrong >= 1
                || confusion.compareTo(new BigDecimal("0.30")) >= 0;
    }
}
