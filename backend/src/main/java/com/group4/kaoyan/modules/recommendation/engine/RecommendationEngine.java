package com.group4.kaoyan.modules.recommendation.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.constant.ConfusionType;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.constant.LearningSourceType;
import com.group4.kaoyan.modules.learning.dto.KnowledgePointClassification;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.service.KnowledgePointResolver;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.service.AiChatQuestionService;
import com.group4.kaoyan.modules.recommendation.service.QuestionRecommendationService;
import com.group4.kaoyan.modules.studyplan.entity.StudyTask;
import com.group4.kaoyan.modules.studyplan.mapper.StudyTaskMapper;
import com.group4.kaoyan.modules.user.entity.UserProfile;
import com.group4.kaoyan.modules.user.mapper.UserProfileMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 规则式推荐引擎。不调 LLM，规则失败返回空数组。
 *
 * <p>三个场景的规则见《后端 A》文档 §13.2：
 * <ul>
 *   <li>TODAY：逾期未完成 &gt; 高优先级 TODO &gt; 薄弱知识点 &gt; 即将截止</li>
 *   <li>CHAT：校验消息归属 → 匹配科目关键词 → 同科未完成任务 → 无任务时知识点复习</li>
 *   <li>TASK_COMPLETE：同计划下一个未完成 &gt; 同科/薄弱点任务 &gt; 最近聊天相关知识点</li>
 * </ul></p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecommendationEngine {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final BigDecimal C_0_55 = new BigDecimal("0.55");
    private static final BigDecimal C_0_75 = new BigDecimal("0.75");

    /** 科目关键词 → 规范科目名，按顺序匹配，长词优先。 */
    private static final Map<String, String> SUBJECT_KEYWORDS = Map.ofEntries(
            Map.entry("高数", "数学"), Map.entry("高等数学", "数学"), Map.entry("线性代数", "数学"),
            Map.entry("线代", "数学"), Map.entry("概率论", "数学"), Map.entry("数学", "数学"),
            Map.entry("英语", "英语"), Map.entry("阅读理解", "英语"), Map.entry("作文", "英语"),
            Map.entry("政治", "政治"), Map.entry("马原", "政治"), Map.entry("毛中特", "政治"),
            Map.entry("数据结构", "专业课"), Map.entry("操作系统", "专业课"),
            Map.entry("计算机网络", "专业课"), Map.entry("组成原理", "专业课"),
            Map.entry("408", "专业课"), Map.entry("专业课", "专业课"));

    private final StudyTaskMapper studyTaskMapper;
    private final ChatService chatService;
    private final UserProfileMapper userProfileMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final LearningEventService learningEventService;
    private final KnowledgeStateService knowledgeStateService;
    private final KnowledgePointResolver knowledgePointResolver;
    private final QuestionRecommendationService questionRecommendationService;
    private final AiChatQuestionService aiChatQuestionService;
    private final Clock studyClock;

    /**
     * 今日场景推荐：逾期未完成 &gt; 高优先级 TODO &gt; 薄弱知识点 &gt; 即将截止。
     */
    public List<UserRecommendation> generateTODAY(Long userId, LocalDate today) {
        LocalDateTime now = LocalDateTime.now(studyClock);
        List<StudyTask> tasks = studyTaskMapper.selectByUserAndDate(userId, today);
        List<UserRecommendation> result = new ArrayList<>();

        // 规则 1：逾期未完成
        for (StudyTask t : tasks) {
            if (isOverdue(t, now)) {
                result.add(buildRec(userId, "TODAY", "NONE", null, "STUDY_TASK",
                        t.getTitle(), "该任务已逾期,建议尽快完成",
                        "CREATE_TASK", "加入今日计划", null,
                        new BigDecimal("0.95"), t.getEstimatedMinutes(),
                        t.getSubject(), t.getKnowledgePoint(),
                        "TODAY:" + userId + ":OVERDUE:" + t.getId()));
            }
        }

        // 规则 2：高优先级 TODO（priority >= 70）
        List<StudyTask> highPriority = tasks.stream()
                .filter(t -> "TODO".equals(t.getStatus()) && !isOverdue(t, now))
                .filter(t -> t.getPriority() != null && t.getPriority() >= 70)
                .sorted((a, b) -> Integer.compare(b.getPriority(), a.getPriority()))
                .limit(Math.max(0, 3 - result.size()))
                .toList();
        for (StudyTask t : highPriority) {
            result.add(buildRec(userId, "TODAY", "NONE", null, "STUDY_TASK",
                    "优先完成: " + t.getTitle(), "高优先级任务,建议集中处理",
                    "CREATE_TASK", "立即开始", null,
                    new BigDecimal("0.80"), t.getEstimatedMinutes(),
                    t.getSubject(), t.getKnowledgePoint(),
                    "TODAY:" + userId + ":HIGH:" + t.getId()));
        }

        // 规则 3：薄弱知识点（来自 user_profile.weak_points_json）
        for (String weak : extractWeakPoints(userId)) {
            if (result.size() >= 3) break;
            result.add(buildRec(userId, "TODAY", "NONE", null, "KNOWLEDGE",
                    "薄弱知识点复习: " + weak, "画像标记的薄弱点,建议优先巩固",
                    "CREATE_TASK", "开始复习", null,
                    new BigDecimal("0.70"), 25, null, weak,
                    "TODAY:" + userId + ":WEAK:" + weak));
        }

        // 规则 4：即将截止（2 小时内到期且未完成）
        List<StudyTask> dueSoon = tasks.stream()
                .filter(t -> !"COMPLETED".equals(t.getStatus()) && !"CANCELLED".equals(t.getStatus()))
                .filter(t -> t.getDueAt() != null
                        && t.getDueAt().isAfter(now)
                        && t.getDueAt().isBefore(now.plusHours(2)))
                .filter(t -> !isOverdue(t, now))
                .limit(Math.max(0, 3 - result.size()))
                .toList();
        for (StudyTask t : dueSoon) {
            result.add(buildRec(userId, "TODAY", "NONE", null, "STUDY_TASK",
                    "即将截止: " + t.getTitle(), "2 小时内到期,建议先完成",
                    "CREATE_TASK", "立即处理", null,
                    new BigDecimal("0.65"), t.getEstimatedMinutes(),
                    t.getSubject(), t.getKnowledgePoint(),
                    "TODAY:" + userId + ":DUE:" + t.getId()));
        }

        return result.stream().limit(3).toList();
    }

    /**
     * 聊天场景推荐（旧签名）：没有检索命中的知识点，委托到新签名。
     */
    public List<UserRecommendation> generateCHAT(Long userId, Long messageId) {
        return generateCHAT(userId, messageId, List.of());
    }

    /**
     * 聊天场景推荐：答疑完成后基于真实知识点与题库生成。
     *
     * <p>流程：校验消息归属 → 识别知识点 → 幂等写 QUESTION_ASKED / QUESTION_CLASSIFIED
     * → 只对首次事件更新状态 → 检索候选题目 → 无合格题退化为知识点复习。</p>
     */
    public List<UserRecommendation> generateCHAT(Long userId, Long assistantMessageId,
                                                 List<Long> referencedKpIds) {
        List<UserRecommendation> result = new ArrayList<>();
        ChatMessage message = chatService.findMessage(assistantMessageId);
        if (message == null || !userId.equals(message.getUserId())) {
            return result;
        }
        String question = resolveQuestion(message);
        if (question == null || question.isBlank()) {
            return result;
        }

        Optional<KnowledgePointClassification> resolved =
                knowledgePointResolver.resolve(question, referencedKpIds);
        KnowledgePoint classifiedKp = resolved
                .filter(c -> c.confidence() != null && c.confidence().compareTo(C_0_55) >= 0)
                .map(c -> knowledgePointMapper.selectById(c.knowledgePointId()))
                .orElse(null);

        // 优先按本次真实提问让大模型生成 3 道题；固定题库只是兜底。
        AiChatQuestionService.GeneratedSet aiSet = aiChatQuestionService.generateAndPersist(
                assistantMessageId, question, classifiedKp, matchSubject(question), 3);
        if (aiSet != null && !aiSet.questions().isEmpty()) {
            return buildAiQuestionRecs(userId, assistantMessageId, question, aiSet, LocalDateTime.now(studyClock));
        }

        if (resolved.isEmpty()) {
            return List.of(buildFallbackKnowledgeRec(userId, assistantMessageId, question, LocalDateTime.now(studyClock)));
        }
        KnowledgePointClassification classification = resolved.get();
        if (classification.confidence().compareTo(C_0_55) < 0) {
            return List.of(buildFallbackKnowledgeRec(userId, assistantMessageId, question, LocalDateTime.now(studyClock)));
        }
        KnowledgePoint kp = knowledgePointMapper.selectById(classification.knowledgePointId());
        if (kp == null) {
            return List.of(buildFallbackKnowledgeRec(userId, assistantMessageId, question, LocalDateTime.now(studyClock)));
        }

        LocalDateTime now = LocalDateTime.now(studyClock);

        // 1. 提问事件：不带 confidence，避免与分类事件重复做低置信度处理
        LearningEventService.RecordResult asked = learningEventService.record(new LearningEventCommand(
                userId, LearningEventType.QUESTION_ASKED.name(), LearningSourceType.MESSAGE.name(),
                assistantMessageId, assistantMessageId, kp.getId(), classification.intent(), null, null,
                assistantMessageId + ":" + LearningEventType.QUESTION_ASKED.name(), now));
        KnowledgeStateView state = knowledgeStateService.apply(userId, asked.event(), asked.created());

        // 2. 分类事件：带 confidence，低置信度只做短期困惑
        LearningEventService.RecordResult classified = learningEventService.record(new LearningEventCommand(
                userId, LearningEventType.QUESTION_CLASSIFIED.name(), LearningSourceType.MESSAGE.name(),
                assistantMessageId, assistantMessageId, kp.getId(), classification.intent(),
                classification.confidence(), null,
                assistantMessageId + ":" + LearningEventType.QUESTION_CLASSIFIED.name(), now));
        KnowledgeStateView latest = knowledgeStateService.apply(userId, classified.event(), classified.created());
        if (latest != null) {
            state = latest;
        }

        // 3. 只有高置信度才出题目推荐
        ConfusionType confusion = parseConfusion(classification.intent());
        List<QuestionRecommendationService.Candidate> candidates =
                classification.confidence().compareTo(C_0_75) >= 0
                        ? questionRecommendationService.findCandidates(
                                userId, kp, confusion, state, 3)
                        : List.of();

        if (!candidates.isEmpty()) {
            for (QuestionRecommendationService.Candidate candidate : candidates) {
                result.add(buildQuestionRec(userId, assistantMessageId, kp, candidate, now));
            }
            return result;
        }

        // 4. 没有合格题：退化为知识点复习，绝不伪造题目
        result.add(buildKnowledgeRec(userId, assistantMessageId, kp, classification, state, now));
        return result;
    }

    /**
     * Flink 画像驱动推荐：只从已发布题库选题，沿用 7 天题目/24 小时知识点冷却。
     */
    public List<UserRecommendation> generateREALTIME(Long userId, KnowledgePoint kp,
                                                     RealtimeProfileView profile,
                                                     int limit) {
        if (userId == null || kp == null || kp.getId() == null) {
            return List.of();
        }
        BigDecimal mastery = profile == null || profile.masteryScore() == null
                ? BigDecimal.ZERO : profile.masteryScore();
        BigDecimal confusion = profile == null || profile.confusionScore() == null
                ? BigDecimal.ZERO : profile.confusionScore();
        int evidence = profile == null ? 1 : Math.max(1,
                nvl(profile.questionCount5m()) + nvl(profile.wrongCount30m()));
        int recentWrong = profile == null ? 0 : nvl(profile.wrongCount30m());
        boolean wrongDriven = recentWrong > 0;
        KnowledgeStateView state = new KnowledgeStateView(mastery, confusion, evidence, null);
        List<QuestionRecommendationService.Candidate> candidates =
                questionRecommendationService.findRealtimeCandidates(
                        userId, kp, ConfusionType.CONCEPT_MISSING, state, limit, wrongDriven);
        if (candidates.isEmpty()) {
            return List.of();
        }

        LocalDateTime now = LocalDateTime.now(studyClock);
        String reason = wrongDriven
                ? "最近 30 分钟内答错 " + recentWrong
                + " 道题，系统已避开刚做过的原题，优先推荐「" + kp.getName()
                + "」的同题型题库备选题；当前掌握度 "
                + percent(profile.masteryScore()) + "，7 天正确率 "
                + percent(profile.correctRate7d())
                : "近期学习画像显示：掌握度 "
                + percent(profile == null ? BigDecimal.ZERO : profile.masteryScore())
                + "，困惑度 " + percent(profile == null ? BigDecimal.ZERO : profile.confusionScore())
                + "，7 天答题正确率 "
                + percent(profile == null ? BigDecimal.ZERO : profile.correctRate7d())
                + "；最近 5 分钟提问 " + (profile == null ? 0 : nvl(profile.questionCount5m()))
                + " 次，建议巩固「" + kp.getName() + "」";
        List<UserRecommendation> result = new ArrayList<>();
        for (QuestionRecommendationService.Candidate candidate : candidates) {
            Question q = candidate.question();
            int minutes = "EASY".equals(q.getDifficulty()) ? 5
                    : "HARD".equals(q.getDifficulty()) ? 12 : 8;
            String title = (wrongDriven ? "错题巩固：" : "")
                    + "完成 1 道" + kp.getName() + typeName(q.getType());
            UserRecommendation rec = buildRec(userId, "REALTIME_PROFILE", "KNOWLEDGE_POINT", kp.getId(),
                    "QUESTION", title, reason, "CREATE_TASK", "加入今日计划", null,
                    candidate.score(), minutes, kp.getSubject(), kp.getName(),
                    "RT:" + userId + ":" + kp.getId() + ":QUESTION:" + q.getId());
            rec.setKnowledgePointId(kp.getId());
            rec.setQuestionId(q.getId());
            rec.setReasonCode(candidate.reasonCode());
            rec.setDifficulty(q.getDifficulty());
            rec.setSuggestedDueAt(suggestedDueAt(now, minutes));
            rec.setReasonTagsJson(toJson(candidate.reasonTags()));
            result.add(rec);
        }
        return result;
    }

    /**
     * 实时画像规则已触发、但已发布题库没有未做题时的异步 AI 兜底。
     *
     * <p>仍然绑定实时画像知识点与 REALTIME_PROFILE 场景，不伪装成旧 CHAT 推荐；
     * 题目生成成功后由后台任务复用保存与 WebSocket 推送链路。</p>
     */
    public List<UserRecommendation> generateRealtimeWithAi(Long userId, KnowledgePoint kp,
                                                            RealtimeProfileView profile,
                                                            Long sourceMessageId,
                                                            String studentQuestion,
                                                            int limit) {
        if (userId == null || kp == null || kp.getId() == null
                || studentQuestion == null || studentQuestion.isBlank()) {
            return List.of();
        }
        int wanted = Math.min(Math.max(limit, 1), 3);
        AiChatQuestionService.GeneratedSet generated = aiChatQuestionService.generateAndPersist(
                sourceMessageId == null ? 0L : sourceMessageId,
                studentQuestion, kp, kp.getSubject(), wanted);
        if (generated == null || generated.questions().isEmpty()) {
            return List.of();
        }

        LocalDateTime now = LocalDateTime.now(studyClock);
        String reason = "近期学习画像显示：掌握度 "
                + percent(profile == null ? BigDecimal.ZERO : profile.masteryScore())
                + "，困惑度 " + percent(profile == null ? BigDecimal.ZERO : profile.confusionScore())
                + "；当前已发布题库暂未找到合适的新题，AI 已围绕"
                + (sourceMessageId != null && sourceMessageId > 0
                ? "你最近的问题" : "「" + kp.getName() + "」")
                + "动态补充练习";
        List<UserRecommendation> result = new ArrayList<>();
        for (AiChatQuestionService.GeneratedQuestion item : generated.questions()) {
            Question question = item.question();
            int minutes = "EASY".equals(question.getDifficulty()) ? 5
                    : "HARD".equals(question.getDifficulty()) ? 12 : 8;
            String title = kp.getName() + " · " + item.focus();
            UserRecommendation rec = buildRec(
                    userId, "REALTIME_PROFILE", "KNOWLEDGE_POINT", kp.getId(),
                    "QUESTION", title, reason, "CREATE_TASK", "加入今日计划", null,
                    new BigDecimal("0.86"), minutes, kp.getSubject(), kp.getName(),
                    "RT_AI:" + userId + ":" + kp.getId() + ":QUESTION:" + question.getId());
            rec.setKnowledgePointId(kp.getId());
            rec.setQuestionId(question.getId());
            rec.setReasonCode("AI_GENERATED_REALTIME");
            rec.setDifficulty(question.getDifficulty());
            rec.setSuggestedDueAt(suggestedDueAt(now, minutes));
            rec.setReasonTagsJson(toJson(List.of(
                    item.focus(), typeName(question.getType()), "AI 动态生成", "实时画像")));
            result.add(rec);
        }
        return result;
    }

    /**
     * 根据学生刚问的题目生成一条可立即执行的知识点补充建议。
     *
     * <p>它不等待 Flink 画像达到重复提问/错题阈值，是答疑当下的轻量推荐；
     * 后续画像触发时仍会由练习题或 AI 动态题替换。</p>
     */
    public List<UserRecommendation> generateQuestionKnowledgePoint(
            Long userId, Long sourceMessageId, KnowledgePoint kp, String studentQuestion) {
        if (userId == null || kp == null || kp.getId() == null
                || kp.getName() == null || kp.getName().isBlank()) {
            return List.of();
        }
        LocalDateTime now = LocalDateTime.now(studyClock);
        String ask = normalizeQuestionPreview(studentQuestion);
        String reason = ask.isBlank()
                ? "系统从你刚才的问题中识别到「" + kp.getName() + "」，建议先梳理关键概念与易错条件。"
                : "系统从你刚才问的「" + ask + "」中识别到「" + kp.getName()
                + "」，建议先梳理关键概念与易错条件。";
        UserRecommendation rec = buildRec(
                userId, "REALTIME_PROFILE", "KNOWLEDGE_POINT", kp.getId(),
                "KNOWLEDGE_POINT", "梳理「" + kp.getName() + "」", reason,
                "CREATE_TASK", "加入今日计划", null,
                new BigDecimal("0.90"), 10, kp.getSubject(), kp.getName(),
                "RT_QUESTION:" + userId + ":" + sourceMessageId + ":KP:" + kp.getId());
        rec.setKnowledgePointId(kp.getId());
        rec.setReasonCode("QUESTION_KNOWLEDGE_POINT");
        rec.setSuggestedDueAt(suggestedDueAt(now, 10));
        rec.setReasonTagsJson(toJson(List.of("当前提问", "知识点补充", "概念梳理")));
        return List.of(rec);
    }

    private static String normalizeQuestionPreview(String question) {
        if (question == null || question.isBlank()) {
            return "";
        }
        String normalized = question.trim().replaceAll("\\s+", " ");
        return normalized.length() > 28 ? normalized.substring(0, 28) + "…" : normalized;
    }

    private static String percent(BigDecimal value) {
        if (value == null) {
            return "0%";
        }
        return value.multiply(new BigDecimal("100"))
                .setScale(0, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString() + "%";
    }

    /**
     * 任务完成场景推荐：同计划下一未完成 &gt; 同科/薄弱点任务 &gt; 最近聊天相关知识点。
     */
    public List<UserRecommendation> generateTASK_COMPLETE(Long userId, Long taskId) {
        List<UserRecommendation> result = new ArrayList<>();
        StudyTask source = studyTaskMapper.selectById(taskId);
        if (source == null) return result;

        // 规则 1：同计划下一个未完成任务
        List<StudyTask> siblings = studyTaskMapper.selectByPlanId(source.getPlanId()).stream()
                .filter(t -> !"COMPLETED".equals(t.getStatus()) && !"CANCELLED".equals(t.getStatus()))
                .filter(t -> !t.getId().equals(taskId))
                .toList();
        if (!siblings.isEmpty()) {
            StudyTask next = siblings.get(0);
            result.add(buildRec(userId, "TASK_COMPLETE", "TASK", taskId, "STUDY_TASK",
                    next.getTitle(), "趁热打铁,继续下一个任务",
                    "CREATE_TASK", "继续学习", null,
                    new BigDecimal("0.90"), next.getEstimatedMinutes(),
                    next.getSubject(), next.getKnowledgePoint(),
                    "TASK_COMPLETE:" + userId + ":" + taskId + ":NEXT:" + next.getId()));
        }

        // 规则 2：同科未完成任务
        List<StudyTask> sameSubject = studyTaskMapper.selectByUserAndDate(userId, source.getPlanDate()).stream()
                .filter(t -> !"COMPLETED".equals(t.getStatus()) && !"CANCELLED".equals(t.getStatus()))
                .filter(t -> source.getSubject() != null && source.getSubject().equals(t.getSubject()))
                .filter(t -> !t.getId().equals(taskId))
                .filter(t -> !siblings.contains(t))
                .limit(Math.max(0, 3 - result.size()))
                .toList();
        for (StudyTask t : sameSubject) {
            result.add(buildRec(userId, "TASK_COMPLETE", "TASK", taskId, "STUDY_TASK",
                    t.getTitle(), "同科任务,趁感觉好时继续",
                    "CREATE_TASK", "加入任务", null,
                    new BigDecimal("0.75"), t.getEstimatedMinutes(),
                    t.getSubject(), t.getKnowledgePoint(),
                    "TASK_COMPLETE:" + userId + ":" + taskId + ":SUBJECT:" + t.getId()));
        }

        // 规则 3a：同为薄弱点
        for (String weak : extractWeakPoints(userId)) {
            if (result.size() >= 3) break;
            result.add(buildRec(userId, "TASK_COMPLETE", "TASK", taskId, "KNOWLEDGE",
                    "薄弱知识点巩固: " + weak, "刚完成的任务告一段落,顺手补一下薄弱点",
                    "CREATE_TASK", "开始巩固", null,
                    new BigDecimal("0.70"), 25, source.getSubject(), weak,
                    "TASK_COMPLETE:" + userId + ":" + taskId + ":WEAK:" + weak));
        }

        // 规则 3b：最近聊天中的相关知识点
        if (result.size() < 3) {
            ChatMessage latest = chatService.findLatestUserMessage(userId);
            if (latest != null && latest.getContent() != null) {
                String subject = matchSubject(latest.getContent());
                if (subject != null) {
                    String point = extractKnowledgePoint(latest.getContent());
                    result.add(buildRec(userId, "TASK_COMPLETE", "TASK", taskId, "KNOWLEDGE",
                            subject + "回顾: " + point, "结合你最近问过的问题做一次回顾",
                            "CREATE_TASK", "回顾一下", null,
                            new BigDecimal("0.65"), 20, subject, point,
                            "TASK_COMPLETE:" + userId + ":" + taskId + ":CHAT:" + latest.getId()));
                }
            }
        }

        return result.stream().limit(3).toList();
    }

    // ===== 辅助 =====

    private boolean isOverdue(StudyTask t, LocalDateTime now) {
        return !"COMPLETED".equals(t.getStatus())
                && !"CANCELLED".equals(t.getStatus())
                && t.getDueAt() != null
                && t.getDueAt().isBefore(now);
    }

    private String resolveQuestion(ChatMessage message) {
        if (!"assistant".equals(message.getRole())) {
            return message.getContent();
        }
        if (message.getReplyToId() == null) {
            return message.getContent();
        }
        ChatMessage question = chatService.findMessage(message.getReplyToId());
        return question == null ? message.getContent() : question.getContent();
    }

    /** 从文本中匹配科目关键词，命中多个时取最先出现的。 */
    private String matchSubject(String text) {
        if (text == null) return null;
        String subject = null;
        int bestIndex = Integer.MAX_VALUE;
        for (Map.Entry<String, String> e : SUBJECT_KEYWORDS.entrySet()) {
            int idx = text.indexOf(e.getKey());
            if (idx >= 0 && idx < bestIndex) {
                bestIndex = idx;
                subject = e.getValue();
            }
        }
        return subject;
    }

    /** 取问题中最长的一个科目关键词作为知识点名，兜底用「基础知识点」。 */
    private String extractKnowledgePoint(String text) {
        if (text == null) return "基础知识点";
        String best = null;
        for (String keyword : SUBJECT_KEYWORDS.keySet()) {
            if (text.contains(keyword) && (best == null || keyword.length() > best.length())) {
                best = keyword;
            }
        }
        return best == null ? "基础知识点" : best;
    }

    /** 读取画像薄弱点，兼容 List / Map / JSON 字符串三种存储形态。 */
    private List<String> extractWeakPoints(Long userId) {
        UserProfile profile = userProfileMapper.selectByUserId(userId);
        if (profile == null || profile.getWeakPointsJson() == null) {
            return List.of();
        }
        Object raw = profile.getWeakPointsJson();
        Set<String> points = new LinkedHashSet<>();

        if (raw instanceof List<?> list) {
            for (Object item : list) {
                String v = itemToString(item);
                if (v != null) points.add(v);
            }
        } else if (raw instanceof Map<?, ?> map) {
            Object nested = map.get("points");
            if (nested instanceof List<?> list) {
                for (Object item : list) {
                    String v = itemToString(item);
                    if (v != null) points.add(v);
                }
            }
        } else {
            String text = String.valueOf(raw).trim();
            if (text.startsWith("[")) {
                try {
                    List<String> parsed = JSON.readValue(text, new TypeReference<List<String>>() { });
                    parsed.stream().filter(p -> p != null && !p.isBlank()).forEach(points::add);
                } catch (Exception e) {
                    log.debug("薄弱点 JSON 解析失败，忽略 userId={}", userId);
                }
            } else if (!text.isEmpty()) {
                points.add(text);
            }
        }
        return points.stream().filter(p -> !p.isBlank()).limit(3).toList();
    }

    private String itemToString(Object item) {
        if (item == null) return null;
        if (item instanceof Map<?, ?> m) {
            for (String key : List.of("knowledgePoint", "name", "point", "name_")) {
                Object v = m.get(key);
                if (v != null && !String.valueOf(v).isBlank()) {
                    return String.valueOf(v);
                }
            }
            return null;
        }
        String s = String.valueOf(item);
        return s.isBlank() ? null : s;
    }

    private List<UserRecommendation> buildAiQuestionRecs(Long userId, Long messageId, String question,
                                                         AiChatQuestionService.GeneratedSet set,
                                                         LocalDateTime now) {
        KnowledgePoint kp = set.knowledgePoint();
        String ask = question.length() > 28 ? question.substring(0, 28) + "…" : question;
        List<UserRecommendation> result = new ArrayList<>();
        for (AiChatQuestionService.GeneratedQuestion generated : set.questions()) {
            Question q = generated.question();
            int minutes = "EASY".equals(q.getDifficulty()) ? 5
                    : "HARD".equals(q.getDifficulty()) ? 12 : 8;
            String title = kp.getName() + " · " + generated.focus();
            String reason = "针对你刚问的「" + ask + "」，AI 现出了一道「" + generated.focus() + "」题";
            UserRecommendation rec = buildRec(userId, "CHAT", "MESSAGE", messageId, "QUESTION",
                    title, reason, "CREATE_TASK", "加入今日计划", null,
                    new BigDecimal("0.92"), minutes, kp.getSubject(), kp.getName(),
                    "CHAT:" + userId + ":" + messageId + ":AIQ:" + q.getId());
            rec.setKnowledgePointId(kp.getId());
            rec.setQuestionId(q.getId());
            rec.setReasonCode("AI_GENERATED");
            rec.setDifficulty(q.getDifficulty());
            rec.setSuggestedDueAt(suggestedDueAt(now, minutes));
            rec.setReasonTagsJson(toJson(List.of(generated.focus(), typeName(q.getType()), "AI 新题")));
            result.add(rec);
        }
        return result;
    }

    private UserRecommendation buildQuestionRec(Long userId, Long messageId, KnowledgePoint kp,
                                                QuestionRecommendationService.Candidate candidate,
                                                LocalDateTime now) {
        Question q = candidate.question();
        int minutes = "EASY".equals(q.getDifficulty()) ? 5
                : "HARD".equals(q.getDifficulty()) ? 12 : 8;
        String reason = "基于你对「" + kp.getName() + "」的提问，"
                + String.join("；", candidate.reasonTags());
        UserRecommendation rec = buildRec(userId, "CHAT", "MESSAGE", messageId, "QUESTION",
                "完成 1 道" + kp.getName() + typeName(q.getType()), reason,
                "CREATE_TASK", "加入今日计划", null, candidate.score(), minutes,
                kp.getSubject(), kp.getName(),
                "CHAT:" + userId + ":" + messageId + ":QUESTION:" + q.getId());
        rec.setKnowledgePointId(kp.getId());
        rec.setQuestionId(q.getId());
        rec.setReasonCode(candidate.reasonCode());
        rec.setDifficulty(q.getDifficulty());
        rec.setSuggestedDueAt(suggestedDueAt(now, minutes));
        rec.setReasonTagsJson(toJson(candidate.reasonTags()));
        return rec;
    }

    /**
     * 未命中题库知识点时的动态兜底：不伪造题目，只基于本次提问给出一次概念梳理任务，
     * 保证右侧推荐栏对任何真实提问都有可执行的下一步，而不是直接空着。
     */
    private UserRecommendation buildFallbackKnowledgeRec(Long userId, Long messageId,
                                                         String question, LocalDateTime now) {
        String subject = matchSubject(question);
        String topic = extractFallbackTopic(question);
        UserRecommendation rec = buildRec(userId, "CHAT", "MESSAGE", messageId, "KNOWLEDGE_POINT",
                "梳理「" + topic + "」的知识框架",
                "这次提问还没有匹配到题库知识点，先把「" + topic + "」的概念、边界和典型考法理一遍",
                "CREATE_TASK", "加入今日计划", null,
                new BigDecimal("0.60"), 10,
                subject == null ? "综合" : subject, topic,
                "CHAT:" + userId + ":" + messageId + ":FALLBACK");
        rec.setReasonCode("KNOWLEDGE_PRACTICE");
        rec.setDifficulty("EASY");
        rec.setSuggestedDueAt(suggestedDueAt(now, 10));
        rec.setReasonTagsJson(toJson(List.of("概念梳理", "即时答疑")));
        return rec;
    }

    private String extractFallbackTopic(String question) {
        if (question == null || question.isBlank()) {
            return "本次提问";
        }
        String cleaned = question
                .replaceAll("[？?。！!，,；;：:\\n\\r]", " ")
                .replaceAll("什么(是|叫)?|为什么|怎么|如何|请|解释|一下", " ")
                .replaceAll("\\s+", " ")
                .trim();
        String best = "";
        for (String part : cleaned.split(" ")) {
            if (part.length() > best.length()) {
                best = part;
            }
        }
        if (best.isBlank()) {
            best = cleaned;
        }
        if (best.isBlank()) {
            return "本次提问";
        }
        return best.length() > 20 ? best.substring(0, 20) + "…" : best;
    }

    private UserRecommendation buildKnowledgeRec(Long userId, Long messageId, KnowledgePoint kp,
                                                 KnowledgePointClassification classification,
                                                 KnowledgeStateView state, LocalDateTime now) {
        int evidence = state == null ? 0 : state.evidenceCount();
        String reason = evidence <= 1
                ? "当前知识点证据较少，先做一次系统复习"
                : "已累计 " + evidence + " 次相关证据，当前需要针对性巩固";
        List<String> tags = List.of("知识点复习", "难度匹配");
        UserRecommendation rec = buildRec(userId, "CHAT", "MESSAGE", messageId, "KNOWLEDGE_POINT",
                "复习知识点：" + kp.getName(), reason,
                "CREATE_TASK", "加入今日计划", null, new BigDecimal("0.70"), 10,
                kp.getSubject(), kp.getName(),
                "CHAT:" + userId + ":" + messageId + ":KNOWLEDGE_POINT:" + kp.getId());
        rec.setKnowledgePointId(kp.getId());
        rec.setReasonCode(classification.intent() == null ? "KNOWLEDGE_PRACTICE" : classification.intent());
        rec.setDifficulty("EASY");
        rec.setSuggestedDueAt(suggestedDueAt(now, 10));
        rec.setReasonTagsJson(toJson(tags));
        return rec;
    }

    /** 建议截止时间：当天 max(now+时长+10min, 下一个半点)，最晚 23:00；23:00 之后顺延到明日 21:30。 */
    private LocalDateTime suggestedDueAt(LocalDateTime now, int minutes) {
        LocalDateTime dayEnd = now.toLocalDate().atTime(LocalTime.of(23, 0));
        if (!now.isBefore(dayEnd)) {
            return now.toLocalDate().plusDays(1).atTime(LocalTime.of(21, 30));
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

    private static ConfusionType parseConfusion(String intent) {
        if (intent == null) {
            return ConfusionType.UNKNOWN;
        }
        try {
            return ConfusionType.valueOf(intent);
        } catch (IllegalArgumentException e) {
            return ConfusionType.UNKNOWN;
        }
    }

    private static int nvl(Integer value) {
        return value == null ? 0 : value;
    }

    private static String typeName(String type) {
        if (type == null) {
            return "练习题";
        }
        return switch (type) {
            case "SINGLE_CHOICE" -> "单选题";
            case "MULTIPLE_CHOICE" -> "多选题";
            case "TRUE_FALSE" -> "判断题";
            case "SHORT_ANSWER" -> "简答题";
            case "CALCULATION" -> "计算题";
            case "PROOF" -> "证明题";
            default -> "练习题";
        };
    }

    private static String toJson(List<String> tags) {
        try {
            return JSON.writeValueAsString(tags);
        } catch (Exception e) {
            return "[]";
        }
    }

    private UserRecommendation buildRec(Long userId, String scene, String contextType, Long contextId,
                                        String type, String title, String reason, String actionType,
                                        String actionLabel, String actionPath, BigDecimal score,
                                        Integer estimatedMinutes, String subject, String knowledgePoint,
                                        String dedupKey) {
        LocalDateTime now = LocalDateTime.now(studyClock);
        UserRecommendation rec = new UserRecommendation();
        rec.setUserId(userId);
        rec.setScene(scene);
        rec.setContextType(contextType);
        rec.setContextId(contextId);
        rec.setType(type);
        rec.setTitle(title);
        rec.setReason(reason);
        rec.setActionType(actionType);
        rec.setActionLabel(actionLabel);
        rec.setActionPath(actionPath);
        rec.setScore(score);
        rec.setEstimatedMinutes(estimatedMinutes);
        rec.setSubject(subject);
        rec.setKnowledgePoint(knowledgePoint);
        rec.setStatus("ACTIVE");
        rec.setAcceptedTaskId(null);
        rec.setDedupKey(dedupKey);
        rec.setExpiresAt(now.plusDays(1));
        rec.setCreateTime(now);
        rec.setUpdateTime(now);
        return rec;
    }
}
