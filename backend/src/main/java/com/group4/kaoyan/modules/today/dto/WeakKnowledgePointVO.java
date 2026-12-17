package com.group4.kaoyan.modules.today.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.group4.kaoyan.modules.today.support.IsoOffsetDateTimeDeserializer;
import com.group4.kaoyan.modules.today.support.IsoOffsetDateTimeSerializer;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 知识点掌握度条目（{@code GET /api/v1/knowledge-states}，手册 §5.2）。
 *
 * <p>{@code masteryScore} 直接取 {@code user_knowledge_state.mastery_score}，
 * 本模块不重新计算掌握度，只做两位小数展示与薄弱标签映射。</p>
 */
public record WeakKnowledgePointVO(
        Long knowledgePointId,
        String name,
        String subject,
        BigDecimal masteryScore,
        String weaknessLabel,
        Integer wrongCount7d,
        Integer questionCount7d,
        @JsonSerialize(using = IsoOffsetDateTimeSerializer.class) @JsonDeserialize(using = IsoOffsetDateTimeDeserializer.class) OffsetDateTime lastEventAt,
        DeepLinkVO deepLink) {
}