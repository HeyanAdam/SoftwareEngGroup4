package com.group4.kaoyan.modules.learning.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.dto.LearningStreamContext;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.event.WrongAnswerRecordedEvent;
import com.group4.kaoyan.modules.learning.mapper.LearningEventMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 学习事件写入。幂等键是唯一闸门：只有首次插入成功才允许后续更新知识点状态。
 *
 * <p>本类不读取 {@code StpUtil}，聊天后台线程与 MQ 消费者可以安全调用。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LearningEventService {

    private final LearningEventMapper learningEventMapper;
    private final LearningStreamEventPublisher streamEventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock studyClock;
    private final ApplicationEventPublisher applicationEventPublisher;

    /** event 是最终落库（或已存在）的事件；created 表示本次是否真正插入。 */
    public record RecordResult(LearningEvent event, boolean created) {
    }

    /**
     * 写入事件及 Kafka Outbox。两者必须同一事务提交；唯一键冲突在方法内消化。
     */
    @Transactional(rollbackFor = Exception.class)
    public RecordResult record(LearningEventCommand cmd) {
        return record(cmd, LearningStreamContext.empty());
    }

    @Transactional(rollbackFor = Exception.class)
    public RecordResult record(LearningEventCommand cmd, LearningStreamContext context) {
        validate(cmd);

        LearningEvent existing = learningEventMapper.selectByIdempotencyKey(cmd.idempotencyKey());
        if (existing != null) {
            return new RecordResult(existing, false);
        }

        LocalDateTime now = LocalDateTime.now(studyClock);
        LearningEvent event = new LearningEvent();
        event.setUserId(cmd.userId());
        event.setEventType(cmd.eventType());
        event.setSourceType(cmd.sourceType());
        event.setSourceId(cmd.sourceId());
        event.setSessionId(context.sessionId());
        event.setMessageId(cmd.messageId());
        event.setResourceType(context.resourceType());
        event.setResourceId(context.resourceId());
        event.setKnowledgePointId(cmd.knowledgePointId());
        event.setIntent(cmd.intent());
        event.setConfidence(cmd.confidence());
        event.setValue(cmd.value());
        event.setMetadataJson(toMetadataJson(context));
        event.setIdempotencyKey(cmd.idempotencyKey());
        event.setOccurredAt(cmd.occurredAt());
        event.setCreateTime(now);
        try {
            learningEventMapper.insert(event);
            streamEventPublisher.publish(event, context);
            publishWrongAnswerAfterCommit(event);
            return new RecordResult(event, true);
        } catch (DataIntegrityViolationException e) {
            // 并发重复写入：唯一键兜底，回查胜出的那一条
            LearningEvent winner = learningEventMapper.selectByIdempotencyKey(cmd.idempotencyKey());
            if (winner != null) {
                return new RecordResult(winner, false);
            }
            throw e;
        }
    }

    /**
     * 错题即时推荐在事务提交后触发：此时 question_attempt、learning_event 和 Outbox
     * 均已提交，推荐侧可以安全读取刚产生的错题；若事务回滚则不会产生推荐。
     */
    private void publishWrongAnswerAfterCommit(LearningEvent event) {
        if (!LearningEventType.EXERCISE_WRONG.name().equals(event.getEventType())
                || event.getKnowledgePointId() == null) {
            return;
        }
        applicationEventPublisher.publishEvent(new WrongAnswerRecordedEvent(
                event.getUserId(), event.getKnowledgePointId(), event.getSourceId(),
                event.getOccurredAt()));
    }

    private void validate(LearningEventCommand cmd) {
        if (cmd == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "学习事件不能为空");
        }
        if (cmd.userId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "userId 不能为空");
        }
        if (blank(cmd.eventType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "eventType 不能为空");
        }
        if (blank(cmd.sourceType())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "sourceType 不能为空");
        }
        if (blank(cmd.idempotencyKey())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "idempotencyKey 不能为空");
        }
        if (cmd.occurredAt() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "occurredAt 不能为空");
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private String toMetadataJson(LearningStreamContext context) {
        if (context.metadata().isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(context.metadata());
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "事件 metadata 无法序列化");
        }
    }
}
