package com.group4.kaoyan.modules.learning.dto;

import java.math.BigDecimal;

/**
 * 知识点状态视图。weaknessLabel 是给学生看的展示标签，证据不足时为 null。
 */
public record KnowledgeStateView(
        BigDecimal masteryScore,
        BigDecimal shortTermConfusion,
        int evidenceCount,
        String weaknessLabel) {
}
