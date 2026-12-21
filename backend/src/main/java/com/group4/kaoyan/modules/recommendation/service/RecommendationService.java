package com.group4.kaoyan.modules.recommendation.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.StudyTimeUtils;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.constant.LearningSourceType;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.recommendation.dto.*;
import com.group4.kaoyan.modules.recommendation.engine.RecommendationEngine;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.mapper.RecommendationMapper;
import com.group4.kaoyan.modules.studyplan.dto.StudyTaskVO;
import com.group4.kaoyan.modules.studyplan.entity.StudyPlan;
import com.group4.kaoyan.modules.studyplan.entity.StudyTask;
import com.group4.kaoyan.modules.studyplan.mapper.StudyTaskMapper;
import com.group4.kaoyan.modules.studyplan.service.StudyPlanService;
import com.group4.kaoyan.modules.today.service.TodayCacheEvictor;
import com.group4.kaoyan.platform.realtime.delivery.RealtimeDeliveryPort;
import com.group4.kaoyan.platform.realtime.delivery.RealtimeOutboundMessage;
import com.group4.kaoyan.platform.realtime.protocol.RealtimeProtocol;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 推荐 Service。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendationService {

    private final RecommendationMapper recommendationMapper;
    private final RecommendationEngine recommendationEngine;
    private final StudyTaskMapper studyTaskMapper;
    private final StudyPlanService studyPlanService;
    private final ChatService chatService;
    private final KnowledgePointMapper knowledgePointMapper;
    private final QuestionMapper questionMapper;
    private final LearningEventService learningEventService;
    private final KnowledgeStateService knowledgeStateService;
    private final RealtimeDeliveryPort delivery;
    private final TodayCacheEvictor todayCacheEvictor;
    private final ObjectMapper objectMapper;
    private final Clock studyClock;

    private static final List<String> VALID_SCENES =
            List.of("TODAY", "CHAT", "TASK_COMPLETE", "REALTIME_PROFILE");
    private static final List<String> VALID_CONTEXTS = List.of("NONE", "MESSAGE", "TASK", "CONVERSATION");

    /**
     * 查询推荐。首次无缓存时按需生成。
     */
    public RecommendationListVO list(Long userId, String scene, String contextType,
                                      Long contextId, Integer limit) {
        return list(userId, scene, contextType, contextId, limit, false);
    }

    /** 错题本只读取当前错题知识点对应的有效实时推荐，避免展示其他知识点的旧卡片。 */
    public RecommendationListVO listRealtimeByKnowledgePoint(Long userId, Long knowledgePointId,
                                                             Integer limit) {
        if (knowledgePointId == null || knowledgePointId <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "knowledgePointId 必须为正整数");
        }
        int realLimit = limit == null ? 3 : Math.max(1, Math.min(limit, 10));
        LocalDateTime now = LocalDateTime.now(studyClock);
        List<UserRecommendation> active = recommendationMapper
                .selectActiveByUserSceneAndKnowledgePoint(
                        userId, "REALTIME_PROFILE", knowledgePointId, now);
        List<RecommendationVO> items = active.stream()
                .filter(this::displayableRealtimeQuestion)
                .sorted((a, b) -> {
                    int cmp = b.getScore().compareTo(a.getScore());
                    return cmp != 0 ? cmp : Long.compare(b.getId(), a.getId());
                })
                .limit(realLimit)
                .map(this::toVO)
                .toList();
        return new RecommendationListVO(items, StudyTimeUtils.toOffset(now));
    }

    /** 实时推荐卡只能展示仍然已发布、且不是历史 AI 污染题的题目。 */
    private boolean displayableRealtimeQuestion(UserRecommendation recommendation) {
        if (recommendation == null) {
            return false;
        }
        if (recommendation.getQuestionId() == null) {
            return true;
        }
        Question question = questionMapper.selectById(recommendation.getQuestionId());
        if (question == null
                || !"APPROVED".equals(question.getReviewStatus())
                || !"PUBLISHED".equals(question.getPublishStatus())) {
            return false;
        }
        String code = question.getQuestionCode();
        return code == null || !code.startsWith("Q_AI_");
    }

    /**
     * 查询推荐；refresh=true 时作废当前上下文的旧推荐并重新生成一批（“换一批”）。
     */
    public RecommendationListVO list(Long userId, String scene, String contextType,
                                      Long contextId, Integer limit, boolean refresh) {
        String normalizedContextType = contextType == null ? "NONE" : contextType;
        // 参数校验
        if (!VALID_SCENES.contains(scene)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "scene 必须是 TODAY / CHAT / TASK_COMPLETE / REALTIME_PROFILE 之一");
        }
        if (!VALID_CONTEXTS.contains(normalizedContextType)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "contextType 不合法");
        }
        if (!"NONE".equals(normalizedContextType) && contextId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "contextType 非 NONE 时 contextId 必填");
        }
        int realLimit = (limit == null ? 3 : Math.min(limit, 10));

        // 上下文归属校验：上下文不存在 404；存在但不属于当前用户 10009
        validateContextOwnership(userId, normalizedContextType, contextId);

        LocalDateTime now = LocalDateTime.now(studyClock);

        // CHAT 只返回当前答疑上下文的推荐，避免不同会话串推荐
        boolean scoped = "CHAT".equals(scene) && contextId != null;
        boolean realtimeProfile = "REALTIME_PROFILE".equals(scene);
        List<UserRecommendation> existing = realtimeProfile
                ? recommendationMapper.selectActiveByUserScene(userId, scene, now)
                : scoped
                ? recommendationMapper.selectActiveByUserSceneAndContext(
                        userId, scene, normalizedContextType, contextId, now)
                : recommendationMapper.selectActiveByUserScene(userId, scene, now);
        if (realtimeProfile) {
            existing = existing.stream().filter(this::displayableRealtimeQuestion).toList();
        }

        // “换一批”：作废当前上下文的旧主动推荐，再重新生成一批
        if (refresh && scoped && !existing.isEmpty()) {
            for (UserRecommendation old : existing) {
                recommendationMapper.updateDismissed(old.getId(), userId);
            }
            existing = List.of();
        }

        if (existing.isEmpty() && !realtimeProfile) {
            List<UserRecommendation> generated = generateByScene(userId, scene, contextId);
            for (UserRecommendation rec : generated) {
                try {
                    recommendationMapper.insert(rec);
                } catch (DataIntegrityViolationException e) {
                    log.debug("推荐已存在,跳过 userId={} dedupKey={}", userId, rec.getDedupKey());
                }
            }
            existing = scoped
                    ? recommendationMapper.selectActiveByUserSceneAndContext(
                            userId, scene, normalizedContextType, contextId, now)
                    : recommendationMapper.selectActiveByUserScene(userId, scene, now);
        }

        // 排序 + 截断
        existing = existing.stream()
                .sorted((a, b) -> {
                    int cmp = b.getScore().compareTo(a.getScore());
                    if (cmp != 0) return cmp;
                    return Long.compare(b.getId(), a.getId());
                })
                .limit(realLimit)
                .toList();

        List<RecommendationVO> items = existing.stream().map(this::toVO).toList();
        return new RecommendationListVO(items, StudyTimeUtils.toOffset(now));
    }

    /**
     * 根据学生刚问的问题立即生成知识点补充建议并推送。
     *
     * <p>这是答疑当下的基础推荐；不到画像触发阈值也能展示。旧实时建议会被替换，
     * 避免多个问题产生的知识点卡片同时堆叠。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public List<UserRecommendation> generateAndPushQuestionKnowledgePoint(
            Long userId, Long sourceMessageId, Long knowledgePointId, String question) {
        if (userId == null || sourceMessageId == null || knowledgePointId == null) {
            return List.of();
        }
        KnowledgePoint point = knowledgePointMapper.selectById(knowledgePointId);
        if (point == null || (point.getStatus() != null && point.getStatus() != 1)) {
            return List.of();
        }
        List<UserRecommendation> generated = recommendationEngine.generateQuestionKnowledgePoint(
                userId, sourceMessageId, point, question);
        if (generated.isEmpty()) {
            return List.of();
        }
        List<UserRecommendation> persisted = new ArrayList<>();
        for (UserRecommendation rec : generated) {
            try {
                recommendationMapper.insert(rec);
                persisted.add(rec);
            } catch (DataIntegrityViolationException e) {
                log.debug("当前问题知识点建议已存在 userId={} dedupKey={}",
                        userId, rec.getDedupKey());
            }
        }
        if (persisted.isEmpty()) {
            return List.of();
        }
        recommendationMapper.expireActiveRealtimeForUserExcept(
                userId, persisted.stream().map(UserRecommendation::getId).toList());

        String eventId = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("scene", "REALTIME_PROFILE");
        payload.put("contextType", "KNOWLEDGE_POINT");
        payload.put("contextId", point.getId());
        payload.put("knowledgePointId", point.getId());
        payload.put("reason", persisted.get(0).getReason());
        payload.put("items", persisted.stream().map(this::toVO).toList());
        afterCommit(() -> {
            try {
                delivery.pushToUser(userId, new RealtimeOutboundMessage(
                        RealtimeProtocol.TYPE_RECOMMENDATION_UPDATED,
                        "push-question-kp-" + eventId,
                        null, null, StudyTimeUtils.nowOffset().toString(), payload));
            } catch (Exception e) {
                log.warn("当前问题知识点推荐推送失败 userId={} kpId={} err={}",
                        userId, point.getId(), e.getMessage());
            }
        });
        return persisted;
    }

    private List<UserRecommendation> generateByScene(Long userId, String scene, Long contextId) {
        List<UserRecommendation> result = new ArrayList<>();
        switch (scene) {
            case "TODAY" -> result.addAll(recommendationEngine.generateTODAY(userId, LocalDate.now(studyClock)));
            case "CHAT" -> {
                if (contextId != null) {
                    result.addAll(recommendationEngine.generateCHAT(userId, contextId, List.of()));
                }
            }
            case "TASK_COMPLETE" -> {
                if (contextId != null) {
                    result.addAll(recommendationEngine.generateTASK_COMPLETE(userId, contextId));
                }
            }
            default -> { }
        }
        return result;
    }

    /**
     * 答疑完成后生成推荐并推送。失败只记 WARN，不影响答疑本身。
     */
    public List<UserRecommendation> generateAndPushChat(Long userId, Long assistantMessageId,
                                                        List<Long> referencedKpIds) {
        LocalDateTime now = LocalDateTime.now(studyClock);
        List<UserRecommendation> persisted = recommendationMapper.selectActiveByUserSceneAndContext(
                userId, "CHAT", "MESSAGE", assistantMessageId, now);
        // 前端 REST 通常已先生成；这里只推送同一批，避免重复调用大模型出第二批
        if (persisted.isEmpty()) {
            List<UserRecommendation> generated = recommendationEngine.generateCHAT(
                    userId, assistantMessageId, referencedKpIds);
            for (UserRecommendation rec : generated) {
                try {
                    recommendationMapper.insert(rec);
                } catch (DataIntegrityViolationException e) {
                    log.debug("答疑推荐已存在,忽略 userId={} dedupKey={}", userId, rec.getDedupKey());
                }
            }
            persisted = recommendationMapper.selectActiveByUserSceneAndContext(
                    userId, "CHAT", "MESSAGE", assistantMessageId, now);
        }
        if (persisted.isEmpty()) {
            return List.of();
        }

        try {
            String eventId = UUID.randomUUID().toString().replace("-", "");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("eventId", eventId);
            payload.put("scene", "CHAT");
            payload.put("contextType", "MESSAGE");
            payload.put("contextId", assistantMessageId);
            payload.put("items", persisted.stream().map(this::toVO).toList());
            delivery.pushToUser(userId, new RealtimeOutboundMessage(
                    RealtimeProtocol.TYPE_RECOMMENDATION_UPDATED,
                    "push-rec-" + eventId,
                    null, null, StudyTimeUtils.nowOffset().toString(), payload));
        } catch (Exception e) {
            log.warn("答疑推荐推送失败，忽略 userId={} messageId={} err={}",
                    userId, assistantMessageId, e.getMessage());
        }
        return persisted;
    }

    /**
     * 保存 Flink 画像驱动的推荐并推送。重复题目由 dedup_key 唯一键兜底。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<UserRecommendation> saveAndPushRealtime(Long userId, KnowledgePoint point,
                                                         RealtimeProfileView profile,
                                                         Long lastMessageId,
                                                         List<UserRecommendation> generated) {
        if (generated == null || generated.isEmpty()) {
            return List.of();
        }
        List<UserRecommendation> persisted = new ArrayList<>();
        for (UserRecommendation rec : generated) {
            try {
                recommendationMapper.insert(rec);
                persisted.add(rec);
            } catch (DataIntegrityViolationException e) {
                log.debug("实时推荐已存在 userId={} dedupKey={}", userId, rec.getDedupKey());
            }
        }
        if (persisted.isEmpty()) {
            return List.of();
        }
        recommendationMapper.expireActiveRealtimeExcept(
                userId, point.getId(), persisted.stream().map(UserRecommendation::getId).toList());

        String eventId = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("scene", "REALTIME_PROFILE");
        payload.put("contextType", persisted.get(0).getContextType());
        payload.put("contextId", persisted.get(0).getContextId());
        payload.put("knowledgePointId", point.getId());
        payload.put("reason", persisted.get(0).getReason());
        payload.put("items", persisted.stream().map(this::toVO).toList());
        Map<String, Object> profilePayload = new LinkedHashMap<>();
        profilePayload.put("masteryScore", profile.masteryScore());
        profilePayload.put("confusionScore", profile.confusionScore());
        profilePayload.put("questionCount5m", profile.questionCount5m());
        profilePayload.put("wrongCount30m", profile.wrongCount30m());
        profilePayload.put("correctRate7d", profile.correctRate7d());
        profilePayload.put("profileVersion", profile.profileVersion());
        profilePayload.put("lastActiveAt", StudyTimeUtils.toOffset(profile.lastActiveAt()));
        payload.put("profile", profilePayload);
        if (lastMessageId != null) {
            payload.put("lastMessageId", lastMessageId);
        }

        afterCommit(() -> {
            try {
                delivery.pushToUser(userId, new RealtimeOutboundMessage(
                        RealtimeProtocol.TYPE_RECOMMENDATION_UPDATED,
                        "push-realtime-rec-" + eventId,
                        null, null, StudyTimeUtils.nowOffset().toString(), payload));
            } catch (Exception e) {
                log.warn("实时画像推荐推送失败 userId={} kpId={} err={}",
                        userId, point.getId(), e.getMessage());
            }
        });
        return persisted;
    }

    /**
     * 上下文归属校验。上下文不存在 → 404，存在但属于他人 → 10009。
     * 仅 MESSAGE / CONVERSATION / TASK 需要校验；NONE 直接跳过。
     */
    private void validateContextOwnership(Long userId, String contextType, Long contextId) {
        switch (contextType) {
            case "MESSAGE" -> {
                ChatMessage message = chatService.findMessage(contextId);
                if (message == null) {
                    throw new BizException(404, "上下文消息不存在");
                }
                if (!userId.equals(message.getUserId())) {
                    throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该上下文");
                }
            }
            case "CONVERSATION" -> chatService.findOwned(userId, contextId);
            case "TASK" -> {
                StudyTask task = studyTaskMapper.selectById(contextId);
                if (task == null) {
                    throw new BizException(404, "上下文任务不存在");
                }
                if (!userId.equals(task.getUserId())) {
                    throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该上下文");
                }
            }
            default -> { }
        }
    }

    /** 兼容旧调用：targetDate 缺省为今天。 */
    public AcceptRecommendationResult accept(Long userId, Long recId) {
        return accept(userId, recId, null);
    }

    /**
     * 接受推荐。双重幂等: @Idempotent (HTTP 层) + accepted_task_id (Service 层)。
     */
    @Transactional(rollbackFor = Exception.class)
    public AcceptRecommendationResult accept(Long userId, Long recId, String targetDate) {
        // 行锁读取：并发接受同一推荐时，后到请求会在此阻塞，待先到者提交后读到 ACCEPTED，
        // 从而走“返回原任务”分支，保证“一键接受只创建一个任务”。
        UserRecommendation rec = recommendationMapper.selectByIdForUpdate(recId);
        if (rec == null) throw new BizException(404, "推荐不存在");
        if (!rec.getUserId().equals(userId))
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "推荐不属于当前用户");

        if ("DISMISSED".equals(rec.getStatus()) || "EXPIRED".equals(rec.getStatus()))
            throw new BizException(409, "该推荐已失效");

        if (!"CREATE_TASK".equals(rec.getActionType()))
            throw new BizException(409, "该推荐不能直接接受");

        // 已接受 → 返回原任务 (不同幂等 Key 重复接受也不重复建)
        if ("ACCEPTED".equals(rec.getStatus()) && rec.getAcceptedTaskId() != null) {
            StudyTask existingTask = studyTaskMapper.selectById(rec.getAcceptedTaskId());
            if (existingTask != null) {
                return new AcceptRecommendationResult(toVO(rec),
                        StudyPlanService.toTaskVO(existingTask, LocalDateTime.now(studyClock)));
            }
        }

        LocalDate date = parseTargetDate(targetDate);
        LocalDateTime now = LocalDateTime.now(studyClock);
        LocalDateTime dueAt = computeDueAt(date, rec.getEstimatedMinutes(), now);
        StudyPlan plan = studyPlanService.ensurePlan(userId, date);

        // 创建任务（来源只写一次，后续编辑不改）
        StudyTask task = new StudyTask();
        task.setPlanId(plan.getId());
        task.setUserId(userId);
        task.setPlanDate(date);
        task.setTitle(rec.getTitle());
        task.setSubject(rec.getSubject() != null ? rec.getSubject() : "综合");
        task.setKnowledgePoint(rec.getKnowledgePoint());
        task.setKnowledgePointId(rec.getKnowledgePointId());
        task.setQuestionId(rec.getQuestionId());
        task.setSourceType("RECOMMENDATION");
        task.setSourceId(recId);
        task.setEstimatedMinutes(rec.getEstimatedMinutes() != null ? rec.getEstimatedMinutes() : 20);
        task.setDueAt(dueAt);
        task.setStatus("TODO");
        task.setPriority(90);
        task.setVersion(0);
        task.setCreateTime(now);
        task.setUpdateTime(now);
        studyTaskMapper.insert(task);

        // 更新推荐：行锁已保证唯一赢家；若仍影响 0 行说明状态被并发改动，
        // 抛异常触发事务回滚，连带撤销刚插入的任务，避免留下无人认领的孤儿任务。
        if (recommendationMapper.updateAccepted(recId, userId, task.getId()) == 0) {
            throw new BizException(409, "该推荐已被处理，请刷新后重试");
        }

        // 学习事件（唯一键兜底，重复接受不重复加分）
        recordEvent(userId, LearningEventType.RECOMMENDATION_ACCEPTED,
                rec.getKnowledgePointId(), recId + ":ACCEPTED", now);

        // 重查推荐获取最新状态
        UserRecommendation accepted = recommendationMapper.selectById(recId);
        StudyTaskVO taskVO = StudyPlanService.toTaskVO(task, now);

        // 事务提交后：先失效今日页缓存，再推送学习计划更新，避免推送后前端仍读到旧缓存
        todayCacheEvictor.evictAfterCommit(userId);
        Long taskId = task.getId();
        afterCommit(() -> pushStudyPlanUpdated(userId, taskId, taskVO));

        return new AcceptRecommendationResult(toVO(accepted), taskVO);
    }

    /**
     * 忽略推荐。已忽略重复调用仍返回成功。
     */
    @Transactional(rollbackFor = Exception.class)
    public DismissRecommendationResult dismiss(Long userId, Long recId) {
        UserRecommendation rec = recommendationMapper.selectById(recId);
        if (rec == null) throw new BizException(404, "推荐不存在");
        if (!rec.getUserId().equals(userId))
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "推荐不属于当前用户");

        recommendationMapper.updateDismissed(recId, userId);

        recordEvent(userId, LearningEventType.RECOMMENDATION_DISMISSED,
                rec.getKnowledgePointId(), recId + ":DISMISSED",
                LocalDateTime.now(studyClock));

        todayCacheEvictor.evictAfterCommit(userId);
        return new DismissRecommendationResult(recId, "DISMISSED");
    }

    // ===== 内部方法 =====

    private void recordEvent(Long userId, LearningEventType type, Long knowledgePointId,
                             String idempotencyKey, LocalDateTime at) {
        try {
            LearningEventService.RecordResult recorded = learningEventService.record(
                    new LearningEventCommand(userId, type.name(), LearningSourceType.RECOMMENDATION.name(),
                            null, null, knowledgePointId, null, null, null, idempotencyKey, at));
            knowledgeStateService.apply(userId, recorded.event(), recorded.created());
        } catch (Exception e) {
            // 学习事件是增强能力，失败不能回滚推荐本身
            log.warn("写入推荐学习事件失败 userId={} type={} err={}", userId, type, e.getMessage());
        }
    }

    private LocalDate parseTargetDate(String targetDate) {
        LocalDate today = LocalDate.now(studyClock);
        if (targetDate == null || targetDate.isBlank()) {
            return today;
        }
        LocalDate parsed;
        try {
            parsed = LocalDate.parse(targetDate.trim());
        } catch (DateTimeParseException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "targetDate 格式必须为 yyyy-MM-dd");
        }
        if (parsed.isBefore(today)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "targetDate 不能早于今天");
        }
        return parsed;
    }

    /** 当天截止时间：max(now+时长+10min, 下一个半点)，最晚 23:00；23:00 后拒绝并建议明日。 */
    private LocalDateTime computeDueAt(LocalDate date, Integer estimatedMinutes, LocalDateTime now) {
        int minutes = estimatedMinutes == null ? 20 : estimatedMinutes;
        LocalDate today = LocalDate.now(studyClock);
        if (date.equals(today)) {
            LocalDateTime dayEnd = date.atTime(LocalTime.of(23, 0));
            if (!now.isBefore(dayEnd)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "今天已超过 23:00，建议加入明日计划");
            }
            LocalDateTime base = now.withSecond(0).withNano(0);
            int minute = base.getMinute();
            LocalDateTime nextHalf = base.plusMinutes(minute < 30 ? 30 - minute : 60 - minute);
            LocalDateTime candidate = now.plusMinutes(minutes + 10L);
            if (candidate.isBefore(nextHalf)) {
                candidate = nextHalf;
            }
            return candidate.isAfter(dayEnd) ? dayEnd : candidate;
        }
        return date.atTime(LocalTime.of(21, 30));
    }

    private void pushStudyPlanUpdated(Long userId, Long taskId, StudyTaskVO taskVO) {
        try {
            String eventId = UUID.randomUUID().toString().replace("-", "");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("eventId", eventId);
            payload.put("taskId", taskId);
            payload.put("task", taskVO);
            payload.put("reason", "RECOMMENDATION_ACCEPTED");
            delivery.pushToUser(userId, new RealtimeOutboundMessage(
                    RealtimeProtocol.TYPE_STUDY_PLAN_UPDATED,
                    "push-task-" + eventId,
                    null, null, StudyTimeUtils.nowOffset().toString(), payload));
        } catch (Exception e) {
            log.warn("学习计划推送失败，忽略 userId={} taskId={} err={}", userId, taskId, e.getMessage());
        }
    }

    private void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    // ===== VO 转换 =====

    public RecommendationVO toVO(UserRecommendation r) {
        RecommendationVO.KnowledgePointBrief kp = null;
        if (r.getKnowledgePointId() != null) {
            KnowledgePoint point = knowledgePointMapper.selectById(r.getKnowledgePointId());
            if (point != null) {
                kp = new RecommendationVO.KnowledgePointBrief(point.getId(), point.getCode(), point.getName());
            }
        }
        if (kp == null && r.getKnowledgePoint() != null && !r.getKnowledgePoint().isBlank()) {
            kp = new RecommendationVO.KnowledgePointBrief(null, null, r.getKnowledgePoint());
        }

        RecommendationVO.QuestionBrief question = null;
        if (r.getQuestionId() != null) {
            Question q = questionMapper.selectById(r.getQuestionId());
            if (q != null) {
                question = new RecommendationVO.QuestionBrief(q.getId(), preview(q.getStem()),
                        q.getType(), q.getDifficulty(), r.getEstimatedMinutes());
            }
        }

        return new RecommendationVO(r.getId(), r.getScene(), r.getContextType(), r.getContextId(),
                r.getType(), r.getTitle(), r.getReason(), parseTags(r.getReasonTagsJson()),
                r.getActionType(), r.getActionLabel(), r.getActionPath(), r.getScore(),
                r.getEstimatedMinutes(), r.getSubject(), kp, question,
                StudyTimeUtils.toOffset(r.getSuggestedDueAt()), r.getStatus(), r.getAcceptedTaskId(),
                StudyTimeUtils.toOffset(r.getCreateTime()), StudyTimeUtils.toOffset(r.getExpiresAt()));
    }

    private List<String> parseTags(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> tags = objectMapper.readValue(json, new TypeReference<List<String>>() { });
            return tags == null ? List.of() : tags;
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String preview(String stem) {
        if (stem == null) {
            return null;
        }
        return stem.length() > 60 ? stem.substring(0, 60) : stem;
    }
}
