package com.group4.kaoyan.modules.interview.dto;

import com.group4.kaoyan.common.StudyTimeUtils;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 会话列表响应（契约冻结）：{@code {items,total}}。
 * items 只含摘要（id/questionId/questionContent/status/submittedAt/createTime），不含报告全文。
 */
public record SessionPageView(List<SessionItemView> items, long total) {

    public record SessionItemView(
            Long id,
            Long questionId,
            String questionContent,
            String status,
            OffsetDateTime submittedAt,
            OffsetDateTime createTime) {

        public static SessionItemView of(Long id, Long questionId, String questionContent,
                                         String status, LocalDateTime submittedAt,
                                         LocalDateTime createTime) {
            return new SessionItemView(id, questionId, questionContent, status,
                    StudyTimeUtils.toOffset(submittedAt), StudyTimeUtils.toOffset(createTime));
        }
    }
}
