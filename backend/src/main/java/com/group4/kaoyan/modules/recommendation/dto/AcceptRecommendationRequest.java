package com.group4.kaoyan.modules.recommendation.dto;

import jakarta.validation.constraints.Pattern;

/**
 * 接受推荐请求。targetDate 缺省为今天，格式 yyyy-MM-dd。
 */
public record AcceptRecommendationRequest(
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "targetDate 必须是 yyyy-MM-dd")
        String targetDate) {
}
