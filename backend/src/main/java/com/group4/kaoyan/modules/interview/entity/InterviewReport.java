package com.group4.kaoyan.modules.interview.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 复试分析报告（interview_report）。
 *
 * <p>{@code uk_report_session} 唯一约束 + INSERT IGNORE 双保险：
 * MQ 重复消费/任务重跑都不会产生第二份报告。
 * sentenceFeedback / suggestions 是 JSON 列，走 JsonTypeHandler。</p>
 */
@Data
public class InterviewReport {

    private Long id;
    private Long sessionId;
    private Long userId;
    private BigDecimal totalScore;
    private BigDecimal logicScore;
    private BigDecimal completenessScore;
    private BigDecimal expressionScore;
    private BigDecimal professionalScore;
    private String transcript;
    /** JSON 列：[{startMs,endMs,text,issue,level}] */
    private Object sentenceFeedback;
    /** JSON 列：[string, ≤3 条] */
    private Object suggestions;
    /** 语速：字/分钟 */
    private BigDecimal speakRate;
    private Integer fillerCount;
    private Integer longPauseCount;
    private String modelName;
    private LocalDateTime createTime;
}
