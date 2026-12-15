package com.group4.kaoyan.modules.recommendation.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 实时推荐池的可解释状态。
 *
 * <p>空列表不只表示“用户不需要”，也可能是画像尚未形成、画像已过期、等待触发条件或
 * 触发后暂无候选。明确返回状态后，前端才能展示真实原因和还差多少行为。</p>
 */
public record RealtimeRecommendationStatusVO(
        String state,
        RecommendationVO.KnowledgePointBrief knowledgePoint,
        BigDecimal masteryScore,
        BigDecimal confusionScore,
        Integer questionCount5m,
        Integer wrongCount30m,
        BigDecimal correctRate7d,
        OffsetDateTime lastActiveAt,
        Integer profileVersion,
        boolean profileFresh,
        boolean triggerReady,
        TriggerProgress triggerProgress) {

    public record TriggerProgress(
            int questionCount5m,
            int questionCount5mTarget,
            int wrongCount30m,
            int wrongCount30mTarget,
            BigDecimal confusionScore,
            BigDecimal confusionScoreTarget) {
    }
}
