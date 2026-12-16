package com.group4.kaoyan.modules.today.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 错题聚合查询行：一条 = 某用户某题的全部错误尝试聚合。
 *
 * <p>时间用 {@code COALESCE(last_wrong_at, submitted_at, started_at)} 兜底，
 * 兼容 V30 之前写入、没有 {@code last_wrong_at} 的历史记录。</p>
 */
@Data
public class WrongQuestionRow {

    private Long questionId;
    private String stem;
    private String subject;
    private String difficulty;
    private Long knowledgePointId;
    private String knowledgePointName;
    private Integer wrongCount;
    private LocalDateTime lastWrongAt;
}