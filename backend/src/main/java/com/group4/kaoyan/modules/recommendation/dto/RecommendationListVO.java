package com.group4.kaoyan.modules.recommendation.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 推荐列表返回 VO。对应契约 §4.4 RecommendationList.
 */
public record RecommendationListVO(
        List<RecommendationVO> items,
        OffsetDateTime generatedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        RealtimeRecommendationStatusVO realtimeStatus) {

    /** 保持其他推荐场景的既有两字段契约。 */
    public RecommendationListVO(List<RecommendationVO> items, OffsetDateTime generatedAt) {
        this(items, generatedAt, null);
    }
}
