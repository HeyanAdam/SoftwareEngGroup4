package com.group4.kaoyan.modules.recommendation.dto;

/**
 * 接受推荐请求。targetDate 缺省为今天，格式 yyyy-MM-dd。
 */
public record AcceptRecommendationRequest(String targetDate) {
}
