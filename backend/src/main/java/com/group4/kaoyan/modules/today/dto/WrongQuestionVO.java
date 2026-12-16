package com.group4.kaoyan.modules.today.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.group4.kaoyan.modules.today.support.IsoOffsetDateTimeDeserializer;
import com.group4.kaoyan.modules.today.support.IsoOffsetDateTimeSerializer;

import java.time.OffsetDateTime;

/**
 * 错题本条目（{@code GET /api/v1/wrong-questions}，手册 §6.2）。
 *
 * <p>一条 = 同一 {@code questionId} 的全部错误尝试聚合结果，
 * {@code wrongCount} / {@code lastWrongAt} 都是数据库聚合值，不在前端二次去重。</p>
 */
public record WrongQuestionVO(
        Long questionId,
        String stemPreview,
        String subject,
        String difficulty,
        Long knowledgePointId,
        String knowledgePointName,
        Integer wrongCount,
        @JsonSerialize(using = IsoOffsetDateTimeSerializer.class) @JsonDeserialize(using = IsoOffsetDateTimeDeserializer.class) OffsetDateTime lastWrongAt,
        DeepLinkVO deepLink) {
}