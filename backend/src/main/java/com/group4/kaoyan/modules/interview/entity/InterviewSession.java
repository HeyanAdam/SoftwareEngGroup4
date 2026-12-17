package com.group4.kaoyan.modules.interview.entity;

import com.group4.kaoyan.common.mybatis.TimedEntity;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 复试面试会话（interview_session）。
 *
 * <p>状态机：CREATED → UPLOADED → ANALYZING → FINISHED / FAILED。
 * 所有正向迁移都用条件 UPDATE（WHERE status = 旧状态）落库，
 * 并发重复请求第二次改不动行，由调用方转成 409 或幂等返回。</p>
 */
@Data
public class InterviewSession implements TimedEntity {

    public static final String STATUS_CREATED = "CREATED";
    public static final String STATUS_UPLOADED = "UPLOADED";
    public static final String STATUS_ANALYZING = "ANALYZING";
    public static final String STATUS_FINISHED = "FINISHED";
    public static final String STATUS_FAILED = "FAILED";

    private Long id;
    private Long userId;
    private Long questionId;
    private Long mediaFileId;
    private Integer durationSeconds;
    private String status;
    private String failReason;
    private LocalDateTime startedAt;
    private LocalDateTime submittedAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
