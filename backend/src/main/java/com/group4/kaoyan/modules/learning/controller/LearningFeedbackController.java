package com.group4.kaoyan.modules.learning.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.constant.LearningSourceType;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.mapper.LearningEventMapper;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 答疑反馈：没看懂 / 有帮助。
 *
 * <p>反馈是“低反馈更新弱点”的唯一入口，写入 ANSWER_NOT_HELPFUL / ANSWER_HELPFUL
 * 学习事件，并同步更新知识点状态。</p>
 */
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class LearningFeedbackController {

    private final ChatService chatService;
    private final LearningEventService learningEventService;
    private final KnowledgeStateService knowledgeStateService;
    private final LearningEventMapper learningEventMapper;
    private final Clock studyClock;

    public record FeedbackRequest(
            @NotNull(message = "helpful 不能为空")
            Boolean helpful) {
    }

    public record FeedbackResult(Long messageId, boolean helpful) {
    }

    @SaCheckPermission(PermissionConstants.CHAT_SEND)
    @PostMapping("/messages/{messageId}/feedback")
    public R<FeedbackResult> feedback(@PathVariable Long messageId,
                                      @Valid @RequestBody(required = false) FeedbackRequest request) {
        Long userId = SecurityUtils.currentUserId();
        // 只接受显式的 true/false；空 body 或 helpful=null 视为参数错误，
        // 避免前端漏传字段被误判成“没看懂”写入负反馈。
        if (request == null || request.helpful() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "helpful 必须显式传 true 或 false");
        }
        boolean helpful = request.helpful();

        ChatMessage message = chatService.findMessage(messageId);
        if (message == null) {
            throw new BizException(404, "消息不存在");
        }
        if (!userId.equals(message.getUserId())) {
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该消息");
        }
        if (!"assistant".equals(message.getRole())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "只能对助手回答进行反馈");
        }

        // 复用答疑时写入的分类事件，拿到知识点与困惑类型
        LearningEvent classified = learningEventMapper.selectByIdempotencyKey(
                messageId + ":" + LearningEventType.QUESTION_CLASSIFIED.name());
        Long kpId = classified == null ? null : classified.getKnowledgePointId();
        String intent = classified == null ? null : classified.getIntent();

        LearningEventType type = helpful
                ? LearningEventType.ANSWER_HELPFUL : LearningEventType.ANSWER_NOT_HELPFUL;
        LocalDateTime now = LocalDateTime.now(studyClock);
        LearningEventService.RecordResult recorded = learningEventService.record(
                new LearningEventCommand(userId, type.name(), LearningSourceType.MESSAGE.name(),
                        messageId, messageId, kpId, intent, null, null,
                        messageId + ":" + type.name(), now));
        knowledgeStateService.apply(userId, recorded.event(), recorded.created());

        return R.ok(new FeedbackResult(messageId, helpful));
    }
}
