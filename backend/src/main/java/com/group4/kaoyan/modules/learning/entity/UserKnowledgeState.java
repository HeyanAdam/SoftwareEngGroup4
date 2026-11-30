package com.group4.kaoyan.modules.learning.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户知识点状态 (user_knowledge_state)。一人一知识点一条，唯一键兜底并发。
 */
@Data
public class UserKnowledgeState {

    private Long id;
    private Long userId;
    private Long knowledgePointId;
    private BigDecimal masteryScore;
    private BigDecimal shortTermConfusion;
    private Integer evidenceCount;
    private Integer questionCount7d;
    private Integer wrongCount7d;
    private Integer repeatedCount7d;
    private LocalDateTime lastEventAt;
    private LocalDateTime lastRecommendedAt;
    private Integer version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
