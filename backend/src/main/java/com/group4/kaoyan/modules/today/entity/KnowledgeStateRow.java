package com.group4.kaoyan.modules.today.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * {@code user_knowledge_state} + {@code knowledge_point} 的联表查询行。
 *
 * <p>只读投影：不是新的实体表，也不参与写入；写掌握度仍然只走
 * {@code KnowledgeStateService}。</p>
 */
@Data
public class KnowledgeStateRow {

    private Long knowledgePointId;
    private String name;
    private String subject;
    private BigDecimal masteryScore;
    private Integer evidenceCount;
    private Integer wrongCount7d;
    private Integer questionCount7d;
    private LocalDateTime lastEventAt;
}