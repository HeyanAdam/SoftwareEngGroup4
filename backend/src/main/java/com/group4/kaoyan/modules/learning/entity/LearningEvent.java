package com.group4.kaoyan.modules.learning.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 学习事件 (learning_event)。idempotency_key 唯一键是状态更新的唯一闸门。
 */
@Data
public class LearningEvent {

    private Long id;
    private Long userId;
    /** {@link com.group4.kaoyan.modules.learning.constant.LearningEventType} */
    private String eventType;
    private String sourceType;
    private Long sourceId;
    private String sessionId;
    private Long messageId;
    private String resourceType;
    private Long resourceId;
    private Long knowledgePointId;
    /** 困惑类型或题目难度等附加语义 */
    private String intent;
    private BigDecimal confidence;
    private BigDecimal value;
    private String metadataJson;
    private String idempotencyKey;
    private LocalDateTime occurredAt;
    private LocalDateTime createTime;
}
