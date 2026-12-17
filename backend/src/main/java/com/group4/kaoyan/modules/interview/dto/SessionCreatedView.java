package com.group4.kaoyan.modules.interview.dto;

/**
 * 创建会话响应（契约冻结）：{@code {sessionId, question:{id,content,category,prepareSeconds,answerSeconds}}}。
 */
public record SessionCreatedView(Long sessionId, QuestionSnapshot question) {

    /** 题目快照：只带录制页需要展示的字段，不带 referencePoints。 */
    public record QuestionSnapshot(Long id, String content, String category,
                                   Integer prepareSeconds, Integer answerSeconds) {
    }
}
