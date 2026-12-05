package com.group4.kaoyan.modules.recommendation.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户推荐 (user_recommendation)。去重键 dedup_key UNIQUE INDEX 兜底并发。
 */
@Data
public class UserRecommendation {

    private Long id;
    private Long userId;
    /** TODAY / CHAT / TASK_COMPLETE / REALTIME_PROFILE */
    private String scene;
    private String contextType;
    private Long contextId;
    private String type;
    private String title;
    private String reason;
    /** CREATE_TASK / OPEN_CHAT / OPEN_RESOURCE */
    private String actionType;
    private String actionLabel;
    private String actionPath;
    private BigDecimal score;
    private Integer estimatedMinutes;
    private String subject;
    private String knowledgePoint;
    private Long knowledgePointId;
    private Long questionId;
    /** 推荐原因码，如 CONFUSION_TARGETED / KNOWLEDGE_PRACTICE */
    private String reasonCode;
    /** EASY / MEDIUM / HARD */
    private String difficulty;
    private LocalDateTime suggestedDueAt;
    /** JSON 数组字符串，展示用短标签 */
    private String reasonTagsJson;
    /** ACTIVE / ACCEPTED / DISMISSED / EXPIRED */
    private String status;
    private Long acceptedTaskId;
    private String dedupKey;
    private LocalDateTime expiresAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
