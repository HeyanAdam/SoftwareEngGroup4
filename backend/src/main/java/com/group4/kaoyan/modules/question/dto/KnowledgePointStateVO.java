package com.group4.kaoyan.modules.question.dto;

import java.math.BigDecimal;

/**
 * 答题后知识点状态摘要。weaknessLabel 证据不足时为 null。
 */
public record KnowledgePointStateVO(
        Long knowledgePointId,
        BigDecimal masteryScore,
        String weaknessLabel) {
}
