package com.group4.kaoyan.modules.interview.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话列表连表行（MyBatis resultType 直接映射，服务层再转 OffsetDateTime 视图）。
 */
@Data
public class SessionListRow {

    private Long id;
    private Long questionId;
    private String questionContent;
    private String status;
    private LocalDateTime submittedAt;
    private LocalDateTime createTime;
}
