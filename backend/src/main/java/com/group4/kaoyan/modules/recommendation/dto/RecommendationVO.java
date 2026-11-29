package com.group4.kaoyan.modules.recommendation.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 推荐返回 VO。对应实时推荐契约 §8。
 *
 * <p>知识点改为对象（id/code/name），题目带题干摘要；时间统一使用带 +08:00 的
 * {@link OffsetDateTime}。</p>
 */
public record RecommendationVO(
        Long id,
        String scene,
        String contextType,
        Long contextId,
        String type,
        String title,
        String reason,
        List<String> reasonTags,
        String actionType,
        String actionLabel,
        String actionPath,
        BigDecimal score,
        Integer estimatedMinutes,
        String subject,
        KnowledgePointBrief knowledgePoint,
        QuestionBrief question,
        OffsetDateTime suggestedDueAt,
        String status,
        Long acceptedTaskId,
        OffsetDateTime createdAt,
        OffsetDateTime expiresAt) {

    public record KnowledgePointBrief(Long id, String code, String name) {
    }

    public record QuestionBrief(Long id, String stemPreview, String type,
                                String difficulty, Integer estimatedMinutes) {
    }
}
