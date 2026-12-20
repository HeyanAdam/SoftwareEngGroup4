package com.group4.kaoyan.modules.chat.stream;

/**
 * 流式问答的业务入参（不含任何 HTTP/SSE 对象，后台任务可以直接构造）。
 *
 * <p>{@code requestId} 是链路追踪号；{@code clientMessageId} 是幂等键，
 * 两者不可混用（A-2 的唯一约束建在 {@code clientMessageId} 上）。</p>
 *
 * <p>{@code imageTaskId} 为拍照搜题的识别任务：非空时走引导式解题 Prompt，
 * 并把题目图片写成用户消息的附件；追问时为 null，靠会话历史恢复题目。</p>
 *
 * <p>{@code askedQuestion} 是学生基于识别结果提出的问题：与确认后的题干分开传，
 * 检索与题库匹配仍按题干走，模型按学生的具体问题作答。</p>
 */
public record ChatStreamCommand(
        Long userId,
        Long conversationId,
        Long kbId,
        String question,
        String requestId,
        String clientMessageId,
        Long imageTaskId,
        String askedQuestion) {

    public ChatStreamCommand {
        question = question == null ? null : question.trim();
        askedQuestion = askedQuestion == null || askedQuestion.isBlank() ? null : askedQuestion.trim();
    }

    /** 兼容旧调用：纯文字答疑，无图片任务。 */
    public ChatStreamCommand(Long userId, Long conversationId, Long kbId, String question,
                             String requestId, String clientMessageId) {
        this(userId, conversationId, kbId, question, requestId, clientMessageId, null, null);
    }
}