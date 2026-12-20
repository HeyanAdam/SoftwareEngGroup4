package com.group4.kaoyan.modules.chat.stream;

import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.security.RoleConstants;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 一次 AI 请求的完整上下文：会话归属、角色、知识库可见范围全部显式携带。
 *
 * <p>A-1 起，流式核心<b>不再读取 HTTP 线程里的 {@code StpUtil}</p>：
 * HTTP 入口只负责把登录态翻译成本对象，MQ 消费者 / 后台任务则从任务载荷重建，
 * 这样同一个核心既能跑在 Tomcat 线程，也能跑在 RabbitMQ 监听线程。</p>
 */
public record AiRequestContext(
        Long userId,
        Long conversationId,
        Long kbId,
        boolean adminScope,
        Set<String> roles,
        String requestId,
        String streamId,
        String clientMessageId,
        Long imageTaskId,
        String askedQuestion) {

    /** 兼容旧调用：普通文字答疑没有图片任务。 */
    public AiRequestContext(Long userId, Long conversationId, Long kbId, boolean adminScope,
                            Set<String> roles, String requestId, String streamId, String clientMessageId) {
        this(userId, conversationId, kbId, adminScope, roles, requestId, streamId, clientMessageId,
                null, null);
    }

    public AiRequestContext {
        roles = roles == null ? Set.of() : Set.copyOf(new LinkedHashSet<>(roles));
        requestId = blankToNull(requestId) == null ? UUID.randomUUID().toString() : requestId;
        streamId = blankToNull(streamId) == null ? UUID.randomUUID().toString() : streamId;
        askedQuestion = blankToNull(askedQuestion);
    }

    /** HTTP 入口专用：此处是唯一允许触碰 {@code StpUtil} 的地方。 */
    public static AiRequestContext fromHttp(ChatStreamCommand command) {
        Set<String> roles = new LinkedHashSet<>(StpUtil.getRoleList());
        return new AiRequestContext(
                command.userId(),
                command.conversationId(),
                command.kbId(),
                roles.contains(RoleConstants.SYSTEM_ADMIN),
                roles,
                command.requestId(),
                null,
                command.clientMessageId(),
                command.imageTaskId(),
                command.askedQuestion());
    }

    /** 后台任务专用：不依赖任何登录态，管理员视角来自任务载荷。 */
    public static AiRequestContext forBackground(Long userId,
                                                Long conversationId,
                                                Long kbId,
                                                boolean adminScope,
                                                Set<String> roles,
                                                String requestId,
                                                String streamId,
                                                String clientMessageId) {
        return new AiRequestContext(userId, conversationId, kbId, adminScope, roles,
                requestId, streamId, clientMessageId, null, null);
    }

    /** 后台任务专用（带图片题）：异步聊天消费者用它重建完整上下文。 */
    public static AiRequestContext forBackground(Long userId,
                                                Long conversationId,
                                                Long kbId,
                                                boolean adminScope,
                                                Set<String> roles,
                                                String requestId,
                                                String streamId,
                                                String clientMessageId,
                                                Long imageTaskId,
                                                String askedQuestion) {
        return new AiRequestContext(userId, conversationId, kbId, adminScope, roles,
                requestId, streamId, clientMessageId, imageTaskId, askedQuestion);
    }

    public boolean isAdmin() {
        return adminScope;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
