package com.group4.kaoyan.modules.learning.dto;

import java.math.BigDecimal;

/**
 * 知识点识别结果。confidence 由确定性规则给出，不调用 LLM。
 */
public record KnowledgePointClassification(
        Long knowledgePointId,
        String intent,
        BigDecimal confidence) {
}
