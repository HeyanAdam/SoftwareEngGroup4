package com.group4.kaoyan.modules.learning.validator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.dto.LearningEventBatchRequest;
import com.group4.kaoyan.modules.learning.dto.LearningEventRequest;
import com.group4.kaoyan.modules.learning.dto.LearningStreamContext;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.mapper.RecommendationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class ClientLearningEventValidator {

    private static final int MAX_BATCH = 20;
    private static final Set<String> ALLOWED = Set.of(
            "SEARCH_SUBMITTED",
            "DOCUMENT_VIEWED",
            "RECOMMENDATION_IMPRESSION",
            "RECOMMENDATION_CLICKED",
            "RECOMMENDATION_ACCEPTED",
            "RECOMMENDATION_DISMISSED");

    private final KnowledgePointMapper knowledgePointMapper;
    private final RecommendationMapper recommendationMapper;
    private final ObjectMapper objectMapper;
    private final Clock studyClock;

    public record Validated(Long userId, String sessionId, LearningEventRequest event,
                            Long knowledgePointId, LearningStreamContext context) {
    }

    public List<Validated> validate(Long userId, LearningEventBatchRequest batch) {
        if (userId == null) {
            throw new BizException(401, "未登录或登录已失效");
        }
        if (batch == null || batch.events() == null || batch.events().isEmpty()) {
            throw invalid("events 不能为空");
        }
        if (batch.events().size() > MAX_BATCH) {
            throw invalid("单批最多 20 条事件");
        }
        String sessionId = text(batch.sessionId(), 80, "sessionId", true);
        List<Validated> result = new ArrayList<>(batch.events().size());
        for (LearningEventRequest event : batch.events()) {
            result.add(validateOne(userId, sessionId, event));
        }
        return List.copyOf(result);
    }

    private Validated validateOne(Long userId, String sessionId, LearningEventRequest event) {
        if (event == null) {
            throw invalid("事件不能为空");
        }
        String eventId = text(event.eventId(), 80, "eventId", true);
        String eventType = text(event.eventType(), 40, "eventType", true).toUpperCase(Locale.ROOT);
        if (!ALLOWED.contains(eventType)) {
            throw invalid("不允许客户端上报事件类型：" + eventType);
        }
        if (event.occurredAt() == null) {
            throw invalid("occurredAt 不能为空");
        }
        OffsetDateTime now = OffsetDateTime.now(studyClock);
        if (event.occurredAt().isAfter(now.plusMinutes(5))) {
            throw invalid("occurredAt 不能晚于当前时间 5 分钟");
        }
        if (event.occurredAt().isBefore(now.minusDays(30))) {
            throw invalid("occurredAt 超出允许补发范围");
        }
        if (event.durationMs() != null && (event.durationMs() < 0 || event.durationMs() > 86_400_000L)) {
            throw invalid("durationMs 超出范围");
        }

        String resourceType = text(event.resourceType(), 32, "resourceType", false);
        if (resourceType != null) {
            resourceType = resourceType.toUpperCase(Locale.ROOT);
        }
        Long knowledgePointId = event.knowledgePointId();
        UserRecommendation recommendation = null;
        if ("RECOMMENDATION".equals(resourceType)) {
            if (event.resourceId() == null) {
                throw invalid("推荐事件必须提供 resourceId");
            }
            recommendation = recommendationMapper.selectById(event.resourceId());
            if (recommendation == null) {
                throw new BizException(404, "推荐资源不存在");
            }
            if (!userId.equals(recommendation.getUserId())) {
                throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权上报该推荐事件");
            }
            if (knowledgePointId == null) {
                knowledgePointId = recommendation.getKnowledgePointId();
            } else if (recommendation.getKnowledgePointId() != null
                    && !knowledgePointId.equals(recommendation.getKnowledgePointId())) {
                throw invalid("knowledgePointId 与推荐资源不一致");
            }
        }
        if (knowledgePointId != null) {
            KnowledgePoint point = knowledgePointMapper.selectById(knowledgePointId);
            if (point == null || (point.getStatus() != null && point.getStatus() != 1)) {
                throw invalid("knowledgePointId 不存在或已停用");
            }
        }

        String metadataJson;
        try {
            metadataJson = objectMapper.writeValueAsString(
                    event.metadata() == null ? java.util.Map.of() : event.metadata());
        } catch (Exception e) {
            throw invalid("metadata 无法序列化");
        }
        if (metadataJson.length() > 4096) {
            throw invalid("metadata 不能超过 4KB");
        }
        String subjectCode = text(event.subjectCode(), 32, "subjectCode", false);
        LearningStreamContext context = new LearningStreamContext(
                eventId, sessionId, subjectCode, resourceType, event.resourceId(),
                event.durationMs(), event.metadata());
        return new Validated(userId, sessionId, event, knowledgePointId, context);
    }

    private String text(String value, int max, String field, boolean required) {
        String trimmed = value == null ? null : value.trim();
        if (required && (trimmed == null || trimmed.isEmpty())) {
            throw invalid(field + " 不能为空");
        }
        if (trimmed != null && trimmed.length() > max) {
            throw invalid(field + " 长度不能超过 " + max);
        }
        return trimmed;
    }

    private BizException invalid(String message) {
        return new BizException(ErrorCode.PARAM_INVALID, message);
    }
}
