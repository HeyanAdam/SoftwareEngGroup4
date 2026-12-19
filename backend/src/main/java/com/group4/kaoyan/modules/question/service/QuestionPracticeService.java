package com.group4.kaoyan.modules.question.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.StudyTimeUtils;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.constant.LearningSourceType;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.question.constant.AttemptStatus;
import com.group4.kaoyan.modules.question.dto.*;
import com.group4.kaoyan.modules.question.entity.QuestionAttempt;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.mapper.RecommendationMapper;
import com.group4.kaoyan.modules.studyplan.entity.StudyTask;
import com.group4.kaoyan.modules.studyplan.mapper.StudyTaskMapper;
import com.group4.kaoyan.modules.today.service.TodayCacheEvictor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 题目练习：取题、开始尝试、提交答案。
 *
 * <p>取题不返回答案与解析；提交后写 EXERCISE_CORRECT / EXERCISE_WRONG 学习事件，
 * 只有事件首次写入才更新知识点状态。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuestionPracticeService {

    private static final BigDecimal CORRECT_EASY_DELTA = new BigDecimal("0.10");
    private static final BigDecimal CORRECT_HARD_DELTA = new BigDecimal("0.20");
    private static final List<BankDefinition> PRACTICE_BANKS = List.of(
            new BankDefinition("数学一", "数学一"),
            new BankDefinition("CS408", "408"));

    private record BankDefinition(String subject, String label) {
    }

    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final QuestionAttemptMapper attemptMapper;
    private final RecommendationMapper recommendationMapper;
    private final StudyTaskMapper studyTaskMapper;
    private final LearningEventService learningEventService;
    private final KnowledgeStateService knowledgeStateService;
    private final TodayCacheEvictor todayCacheEvictor;
    private final ObjectMapper objectMapper;
    private final Clock studyClock;

    /** 学生端练习目录：只查询已审核、已发布题目，绝不返回答案与解析。 */
    public QuestionCatalogPage catalog(String subject, int pageNum, int pageSize) {
        int safePage = Math.max(1, pageNum);
        int safeSize = Math.max(1, Math.min(50, pageSize));
        String normalizedSubject = subject == null ? "" : subject.trim();
        LambdaQueryWrapper<Question> query = new LambdaQueryWrapper<Question>()
                .eq(Question::getReviewStatus, KnowledgeConstants.REVIEW_APPROVED)
                .eq(Question::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED)
                .eq(!normalizedSubject.isBlank(), Question::getSubject, normalizedSubject)
                .orderByDesc(Question::getUpdateTime)
                .orderByAsc(Question::getId);
        IPage<Question> result = questionMapper.selectPage(new Page<>(safePage, safeSize), query);
        List<QuestionCatalogItem> items = result.getRecords().stream()
                .map(this::toCatalogItem)
                .toList();
        return new QuestionCatalogPage(items, result.getTotal(), questionMapper.selectPublishedSubjects());
    }

    private QuestionCatalogItem toCatalogItem(Question question) {
        List<QuestionPracticeVO.KnowledgePointBrief> points = new ArrayList<>();
        for (Long kpId : questionKpMapper.selectPrimaryKpIds(question.getId())) {
            KnowledgePoint kp = knowledgePointMapper.selectById(kpId);
            if (kp != null) {
                points.add(new QuestionPracticeVO.KnowledgePointBrief(kp.getId(), kp.getName()));
            }
        }
        return new QuestionCatalogItem(question.getId(), question.getStem(), question.getSubject(),
                question.getType(), question.getDifficulty(), points);
    }

    public QuestionPracticeVO practice(Long questionId) {
        Question question = requirePracticeable(questionId);
        List<QuestionPracticeVO.KnowledgePointBrief> points = new ArrayList<>();
        for (Long kpId : questionKpMapper.selectPrimaryKpIds(questionId)) {
            KnowledgePoint kp = knowledgePointMapper.selectById(kpId);
            if (kp != null) {
                points.add(new QuestionPracticeVO.KnowledgePointBrief(kp.getId(), kp.getName()));
            }
        }
        return new QuestionPracticeVO(question.getId(), question.getQuestionCode(), question.getType(),
                question.getDifficulty(), question.getStem(), parseOptions(question.getOptionsJson()), points);
    }

    /** 两个总题库入口及当前用户各自的续答进度。 */
    public List<PracticeBankView> banks(Long userId) {
        return PRACTICE_BANKS.stream()
                .map(bank -> bankView(userId, bank))
                .toList();
    }

    /** 单题库进度。subject 使用题库真实科目编码，避免“专业课”和 CS408 混用。 */
    public PracticeBankView bank(Long userId, String subject) {
        String normalized = subject == null ? "" : subject.trim();
        BankDefinition definition = PRACTICE_BANKS.stream()
                .filter(bank -> bank.subject().equals(normalized))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.PARAM_INVALID, "暂不支持该练习题库"));
        return bankView(userId, definition);
    }

    private PracticeBankView bankView(Long userId, BankDefinition definition) {
        List<Question> questions = questionMapper.selectPublishedBySubject(definition.subject()).stream()
                .sorted(Comparator.comparing(Question::getId))
                .toList();
        Set<Long> answeredIds = new HashSet<>(
                attemptMapper.selectSubmittedQuestionIds(userId, definition.subject()));
        int answered = (int) questions.stream()
                .filter(question -> answeredIds.contains(question.getId()))
                .count();
        Long nextQuestionId = questions.stream()
                .map(Question::getId)
                .filter(id -> !answeredIds.contains(id))
                .findFirst()
                .orElse(null);
        return new PracticeBankView(
                definition.subject(),
                definition.label(),
                questions.size(),
                answered,
                nextQuestionId,
                !questions.isEmpty() && nextQuestionId == null);
    }

    @Transactional(rollbackFor = Exception.class)
    public StartAttemptResult start(Long userId, StartAttemptRequest req) {
        if (req == null || req.questionId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "questionId 必填");
        }
        requirePracticeable(req.questionId());
        validateRecommendation(userId, req.recommendationId());
        validateTask(userId, req.taskId());

        if (req.recommendationId() == null) {
            QuestionAttempt open = attemptMapper.selectOpenByUserAndQuestion(userId, req.questionId());
            if (open != null) {
                return toStartResult(open);
            }
        }

        if (req.recommendationId() != null) {
            QuestionAttempt existing = attemptMapper.selectByUserAndRecommendation(
                    userId, req.recommendationId());
            if (existing != null) {
                return toStartResult(existing);
            }
        }

        LocalDateTime now = LocalDateTime.now(studyClock);
        QuestionAttempt attempt = new QuestionAttempt();
        attempt.setUserId(userId);
        attempt.setQuestionId(req.questionId());
        attempt.setRecommendationId(req.recommendationId());
        attempt.setTaskId(req.taskId());
        attempt.setStatus(AttemptStatus.STARTED.name());
        attempt.setStartedAt(now);
        try {
            attemptMapper.insert(attempt);
        } catch (DataIntegrityViolationException e) {
            QuestionAttempt winner = req.recommendationId() == null ? null
                    : attemptMapper.selectByUserAndRecommendation(userId, req.recommendationId());
            if (winner != null) {
                return toStartResult(winner);
            }
            throw e;
        }

        Long kpId = primaryKpId(req.questionId());
        if (kpId != null) {
            LearningEventCommand cmd = new LearningEventCommand(
                    userId, LearningEventType.EXERCISE_STARTED.name(),
                    LearningSourceType.ATTEMPT.name(), attempt.getId(), null, kpId,
                    null, null, null, attempt.getId() + ":" + LearningEventType.EXERCISE_STARTED.name(), now);
            learningEventService.record(cmd);
        }
        // 开始练习同样会改变今日页（练习中状态、事件时间），统一走提交后失效。
        todayCacheEvictor.evictAfterCommit(userId);
        return toStartResult(attempt);
    }

    @Transactional(rollbackFor = Exception.class)
    public SubmitAttemptResult submit(Long userId, Long attemptId, String answer) {
        QuestionAttempt attempt = attemptMapper.selectById(attemptId);
        if (attempt == null) {
            throw new BizException(404, "答题记录不存在");
        }
        if (!attempt.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该答题记录");
        }
        if (!AttemptStatus.STARTED.name().equals(attempt.getStatus())) {
            throw new BizException(409, "该题目已提交");
        }

        Question question = questionMapper.selectById(attempt.getQuestionId());
        if (question == null) {
            throw new BizException(404, "题目不存在");
        }

        boolean correct = judge(answer, question.getAnswer(), question.getType());
        LocalDateTime now = LocalDateTime.now(studyClock);
        int duration = (int) Math.max(0, Duration.between(
                attempt.getStartedAt() == null ? now : attempt.getStartedAt(), now).getSeconds());

        attempt.setAnswer(answer);
        attempt.setCorrect(correct);
        attempt.setStatus(AttemptStatus.SUBMITTED.name());
        attempt.setSubmittedAt(now);
        attempt.setDurationSeconds(duration);
        // V30 公共列：答错时记录最近错误时间，错题本与今日页按它排序；答对不改已有历史
        attempt.setLastWrongAt(correct ? null : now);
        if (attemptMapper.submit(attempt) == 0) {
            throw new BizException(409, "该题目已提交");
        }

        Long kpId = primaryKpId(attempt.getQuestionId());
        KnowledgePointStateVO stateVO = null;
        if (kpId != null) {
            LearningEventType type = correct
                    ? LearningEventType.EXERCISE_CORRECT : LearningEventType.EXERCISE_WRONG;
            BigDecimal value = correct
                    ? (isHard(question.getDifficulty()) ? CORRECT_HARD_DELTA : CORRECT_EASY_DELTA)
                    : null;
            LearningEventCommand cmd = new LearningEventCommand(
                    userId, type.name(), LearningSourceType.ATTEMPT.name(), attempt.getId(), null, kpId,
                    question.getDifficulty(), null, value,
                    attempt.getId() + ":" + type.name(), now);
            LearningEventService.RecordResult recorded = learningEventService.record(cmd);
            KnowledgeStateView view = knowledgeStateService.apply(userId, recorded.event(), recorded.created());
            if (view != null) {
                stateVO = new KnowledgePointStateVO(kpId, view.masteryScore(), view.weaknessLabel());
            }
        }

        // 交卷改变错题与掌握度：事务提交后失效今日页缓存
        todayCacheEvictor.evictAfterCommit(userId);

        return new SubmitAttemptResult(attempt.getId(), correct, question.getAnswer(),
                question.getExplanation(), stateVO);
    }

    private Question requirePracticeable(Long questionId) {
        Question question = questionId == null ? null : questionMapper.selectById(questionId);
        if (question == null
                || !KnowledgeConstants.REVIEW_APPROVED.equals(question.getReviewStatus())
                || !KnowledgeConstants.PUBLISH_PUBLISHED.equals(question.getPublishStatus())) {
            throw new BizException(404, "题目尚未发布");
        }
        return question;
    }

    private void validateRecommendation(Long userId, Long recommendationId) {
        if (recommendationId == null) {
            return;
        }
        UserRecommendation rec = recommendationMapper.selectById(recommendationId);
        if (rec == null) {
            throw new BizException(404, "推荐不存在");
        }
        if (!rec.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该推荐");
        }
        if (!"ACTIVE".equals(rec.getStatus()) && !"ACCEPTED".equals(rec.getStatus())) {
            throw new BizException(409, "该推荐已失效");
        }
    }

    private void validateTask(Long userId, Long taskId) {
        if (taskId == null) {
            return;
        }
        StudyTask task = studyTaskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(404, "任务不存在");
        }
        if (!task.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该任务");
        }
    }

    private Long primaryKpId(Long questionId) {
        List<Long> ids = questionKpMapper.selectPrimaryKpIds(questionId);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private StartAttemptResult toStartResult(QuestionAttempt attempt) {
        return new StartAttemptResult(attempt.getId(), attempt.getQuestionId(), attempt.getStatus(),
                StudyTimeUtils.toOffset(attempt.getStartedAt()));
    }

    private Map<String, String> parseOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(optionsJson,
                    new TypeReference<LinkedHashMap<String, String>>() { });
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            log.debug("题目选项 JSON 解析失败，按空选项返回");
            return Map.of();
        }
    }

    /**
     * 判分：统一 trim + 大写；多选题按集合比较，判断题归一化。
     *
     * <p>公开为 public 供模考交卷复用同一套判分口径，避免在模考模块复制第二套规则。</p>
     */
    public static boolean judge(String answer, String correctAnswer, String type) {
        if (correctAnswer == null) {
            return false;
        }
        String submitted = normalize(answer);
        String expected = normalize(correctAnswer);
        if ("MULTIPLE_CHOICE".equals(type)) {
            return normalizeMulti(submitted).equals(normalizeMulti(expected));
        }
        if ("TRUE_FALSE".equals(type)) {
            return normalizeBoolean(submitted).equals(normalizeBoolean(expected));
        }
        return submitted.equals(expected);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeMulti(String value) {
        if (value.isEmpty()) {
            return "";
        }
        String[] parts = value.replace('，', ',').replace('；', ';').split("[,;]");
        return java.util.Arrays.stream(parts)
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .sorted(Comparator.naturalOrder())
                .reduce((a, b) -> a + "," + b)
                .orElse("");
    }

    private static String normalizeBoolean(String value) {
        if (List.of("正确", "对", "√", "T", "TRUE").contains(value)) {
            return "TRUE";
        }
        if (List.of("错误", "错", "×", "F", "FALSE").contains(value)) {
            return "FALSE";
        }
        return value;
    }

    private static boolean isHard(String difficulty) {
        return "MEDIUM".equals(difficulty) || "HARD".equals(difficulty);
    }
}
