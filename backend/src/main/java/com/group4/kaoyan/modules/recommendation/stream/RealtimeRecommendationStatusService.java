package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.common.StudyTimeUtils;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.recommendation.dto.RealtimeRecommendationStatusVO;
import com.group4.kaoyan.modules.recommendation.dto.RecommendationListVO;
import com.group4.kaoyan.modules.recommendation.dto.RecommendationVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 将实时候选池与最近画像合并成可解释状态，供答疑侧栏和独立推荐页展示。
 */
@Service
@RequiredArgsConstructor
public class RealtimeRecommendationStatusService {

    public static final String READY = "READY";
    public static final String NO_PROFILE = "NO_PROFILE";
    public static final String STALE = "STALE";
    public static final String WAITING = "WAITING";
    public static final String GENERATING = "GENERATING";
    public static final String NO_CANDIDATE = "NO_CANDIDATE";

    private final RealtimeProfileRepository profileRepository;
    private final RealtimeAiCoordinator aiCoordinator;
    private final KnowledgePointMapper knowledgePointMapper;
    private final Clock studyClock;

    public RecommendationListVO enrich(Long userId, RecommendationListVO base) {
        if (base == null) {
            return null;
        }
        List<RecommendationVO> items = base.items() == null ? List.of() : base.items();
        RecommendationVO.KnowledgePointBrief itemPoint = items.stream()
                .filter(item -> item != null && "REALTIME_PROFILE".equals(item.scene()))
                .map(RecommendationVO::knowledgePoint)
                .filter(point -> point != null)
                .findFirst()
                .orElse(null);
        RealtimeRecommendationStatusVO status = buildStatus(
                userId, itemPoint, !items.isEmpty());
        return new RecommendationListVO(base.items(), base.generatedAt(), status);
    }

    public RealtimeRecommendationStatusVO buildStatus(Long userId, boolean hasItems) {
        return buildStatus(userId, null, hasItems);
    }

    private RealtimeRecommendationStatusVO buildStatus(
            Long userId, RecommendationVO.KnowledgePointBrief preferredPoint, boolean hasItems) {
        LocalDateTime now = LocalDateTime.now(studyClock);
        RealtimeProfileView profile = profileRepository.loadLatest(userId);
        if (profile == null) {
            return new RealtimeRecommendationStatusVO(
                    hasItems ? READY : NO_PROFILE,
                    preferredPoint, null, null, 0, 0, null, null, null,
                    false, false,
                    new RealtimeRecommendationStatusVO.TriggerProgress(
                            0, RealtimeRecommendationRules.QUESTION_COUNT_5M_TARGET,
                            0, RealtimeRecommendationRules.WRONG_COUNT_30M_TARGET,
                            BigDecimal.ZERO, RealtimeRecommendationRules.CONFUSION_SCORE_TARGET));
        }

        int questions = profile.questionCount5m() == null ? 0 : profile.questionCount5m();
        int wrong = profile.wrongCount30m() == null ? 0 : profile.wrongCount30m();
        BigDecimal confusion = profile.confusionScore() == null
                ? BigDecimal.ZERO : profile.confusionScore();
        boolean triggerReady = RealtimeRecommendationRules.highNeed(profile);
        boolean profileFresh = profile.lastActiveAt() != null
                && !profile.lastActiveAt().isBefore(now.minusHours(24));

        String state;
        if (hasItems) {
            state = READY;
        } else if (!profileFresh) {
            state = STALE;
        } else if (aiCoordinator.isGenerating(userId, profile.knowledgePointId())) {
            state = GENERATING;
        } else if (!triggerReady) {
            state = WAITING;
        } else {
            state = NO_CANDIDATE;
        }

        RecommendationVO.KnowledgePointBrief point = preferredPoint;
        if (point == null && profile.knowledgePointId() != null) {
            KnowledgePoint entity = knowledgePointMapper.selectById(profile.knowledgePointId());
            point = new RecommendationVO.KnowledgePointBrief(
                    profile.knowledgePointId(),
                    entity == null ? null : entity.getCode(),
                    entity == null ? profile.subjectCode() : entity.getName());
        }

        return new RealtimeRecommendationStatusVO(
                state,
                point,
                profile.masteryScore(),
                confusion,
                questions,
                wrong,
                profile.correctRate7d(),
                StudyTimeUtils.toOffset(profile.lastActiveAt()),
                profile.profileVersion(),
                profileFresh,
                triggerReady,
                new RealtimeRecommendationStatusVO.TriggerProgress(
                        questions,
                        RealtimeRecommendationRules.QUESTION_COUNT_5M_TARGET,
                        wrong,
                        RealtimeRecommendationRules.WRONG_COUNT_30M_TARGET,
                        confusion,
                        RealtimeRecommendationRules.CONFUSION_SCORE_TARGET));
    }
}
