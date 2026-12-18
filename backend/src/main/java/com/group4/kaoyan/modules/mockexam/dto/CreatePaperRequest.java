package com.group4.kaoyan.modules.mockexam.dto;

/**
 * 组卷请求（POST /api/v1/mock-papers）。
 *
 * <p>subject 必须沿用 question.subject 的真实取值；knowledgePointId 只作优先抽题依据，
 * 数量不足时必须回落到同学科补齐。</p>
 */
public record CreatePaperRequest(String subject, Long knowledgePointId, Integer questionCount) {
}