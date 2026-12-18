package com.group4.kaoyan.modules.mockexam.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.mockexam.dto.CreateMockPaperRequest;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperDetail;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperPage;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperQuestionView;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperReport;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperSummary;
import com.group4.kaoyan.modules.mockexam.dto.SubmitMockPaperRequest;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperMapper;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperQuestionMapper;
import com.group4.kaoyan.modules.question.entity.QuestionAttempt;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import com.group4.kaoyan.modules.question.service.QuestionJudge;
import com.group4.kaoyan.modules.today.service.TodayCacheEvictor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 模拟卷组卷、超时前作答读取、同步交卷和错题回流。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MockExamService {

    public static final String STATUS_CREATED = "CREATED";
    public static final String STATUS_SCORED = "SCORED";
    private static final BigDecimal FULL_SCORE = new BigDecimal("100.00");
    private static final BigDecimal CORRECT_HARD_DELTA = new BigDecimal("0.20");
    private static final BigDecimal CORRECT_EASY_DELTA = new BigDecimal("0.10");
    private static final DateTimeFormatter TITLE_TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final MockPaperMapper paperMapper;
    private final MockPaperQuestionMapper paperQuestionMapper;
    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final QuestionAttemptMapper attemptMapper;
    private final LearningEventService learningEventService;
    private final KnowledgeStateService knowledgeStateService;
    private final TodayCacheEvictor todayCacheEvictor;
    private final ObjectMapper objectMapper;
    private final Clock studyClock;

    @Transactional
    public MockPaperDetail create(Long userId, CreateMockPaperRequest request) {
        if (request == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "组卷参数不能为空");
        }
        String subject = request.subject() == null ? "" : request.subject().trim();
        if (subject.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择模拟卷科目");
        }
        int count = request.questionCount() == null ? 5 : request.questionCount();
        if (count < 5 || count > 10) {
            throw new BizException(ErrorCode.PARAM_INVALID, "模拟卷题量必须在 5 到 10 题之间");
        }

        List<Question> selected = selectQuestions(userId, subject, request.knowledgePointId(), count);
        if (selected.size() < count) {
            throw new BizException(409,
                    "该科目已发布题目不足 " + count + " 道，请减少题量或先补充题库");
        }

        LocalDateTime now = LocalDateTime.now(studyClock);
        MockPaper paper = new MockPaper();
        paper.setUserId(userId);
        paper.setTitle(subject + "模拟卷 · " + now.format(TITLE_TIME));
        paper.setSubject(subject);
        paper.setKnowledgePointId(request.knowledgePointId());
        paper.setQuestionCount(selected.size());
        paper.setTotalScore(FULL_SCORE);
        paper.setStatus(STATUS_CREATED);
        paper.setCreateTime(now);
        paper.setUpdateTime(now);
        paperMapper.insert(paper);

        List<BigDecimal> scores = allocateScores(selected.size());
        for (int index = 0; index < selected.size(); index++) {
            MockPaperQuestion row = new MockPaperQuestion();
            row.setPaperId(paper.getId());
            row.setQuestionId(selected.get(index).getId());
            row.setSeq(index + 1);
            row.setScore(scores.get(index));
            row.setCreateTime(now);
            row.setUpdateTime(now);
            paperQuestionMapper.insert(row);
        }
        return detail(userId, paper.getId());
    }

    public MockPaperPage list(Long userId, int pageNum, int pageSize) {
        int page = Math.max(1, pageNum);
        int size = Math.max(1, Math.min(50, pageSize));
        List<MockPaperSummary> items = paperMapper
                .selectPageByUser(userId, (page - 1) * size, size)
                .stream()
                .map(this::toSummary)
                .toList();
        return new MockPaperPage(items, paperMapper.countByUser(userId));
    }

    public MockPaperDetail detail(Long userId, Long paperId) {
        MockPaper paper = requireOwned(userId, paperId);
        boolean scored = STATUS_SCORED.equals(paper.getStatus());
        List<MockPaperQuestion> rows = paperQuestionMapper.selectByPaperId(paperId);
        List<MockPaperQuestionView> questions = new ArrayList<>();
        for (MockPaperQuestion row : rows) {
            Question question = questionMapper.selectById(row.getQuestionId());
            if (question == null) {
                throw new BizException(404, "模拟卷中的题目不存在");
            }
            KnowledgePointBrief point = primaryPoint(question.getId());
            questions.add(new MockPaperQuestionView(
                    row.getSeq(),
                    question.getId(),
                    question.getType(),
                    question.getDifficulty(),
                    question.getStem(),
                    parseOptions(question.getOptionsJson()),
                    row.getScore(),
                    scored ? row.getUserAnswer() : null,
                    scored ? row.getCorrect() : null,
                    scored ? question.getAnswer() : null,
                    scored ? question.getExplanation() : null,
                    point.id(),
                    point.name()));
        }
        return new MockPaperDetail(paper.getId(), paper.getTitle(), paper.getSubject(), paper.getStatus(),
                paper.getQuestionCount(), paper.getTotalScore(), paper.getScore(),
                StudyTimeUtils.toOffset(paper.getSubmittedAt()), questions);
    }

    public MockPaperReport report(Long userId, Long paperId) {
        MockPaper paper = requireOwned(userId, paperId);
        if (!STATUS_SCORED.equals(paper.getStatus())) {
            throw new BizException(409, "交卷后才能查看模考报告");
        }
        return buildReport(paper);
    }

    @Transactional
    public MockPaperReport submit(Long userId, Long paperId, SubmitMockPaperRequest request) {
        MockPaper paper = paperMapper.selectByIdForUpdate(paperId);
        if (paper == null) {
            throw new BizException(404, "模拟卷不存在");
        }
        if (!paper.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权提交这份模拟卷");
        }
        if (STATUS_SCORED.equals(paper.getStatus())) {
            return buildReport(paper);
        }
        if (!STATUS_CREATED.equals(paper.getStatus())) {
            throw new BizException(409, "当前模拟卷状态不允许交卷");
        }

        List<MockPaperQuestion> rows = paperQuestionMapper.selectByPaperId(paperId);
        Map<Long, String> answers = normalizeAnswers(request, rows);
        LocalDateTime now = LocalDateTime.now(studyClock);
        BigDecimal score = BigDecimal.ZERO;
        int correctCount = 0;

        for (MockPaperQuestion row : rows) {
            Question question = questionMapper.selectById(row.getQuestionId());
            if (question == null) {
                throw new BizException(404, "模拟卷中的题目不存在");
            }
            String answer = answers.getOrDefault(row.getQuestionId(), "");
            boolean correct = QuestionJudge.judge(answer, question.getAnswer(), question.getType());
            row.setUserAnswer(answer);
            row.setCorrect(correct);
            row.setAnsweredAt(now);
            row.setUpdateTime(now);
            paperQuestionMapper.updateById(row);
            if (correct) {
                correctCount += 1;
                score = score.add(row.getScore());
            }
            writeAttemptAndLearningEvent(userId, paperId, question, answer, correct, now);
        }

        paper.setScore(score.setScale(2, RoundingMode.HALF_UP));
        paper.setStatus(STATUS_SCORED);
        paper.setSubmittedAt(now);
        paper.setUpdateTime(now);
        paperMapper.updateById(paper);
        todayCacheEvictor.evictAfterCommit(userId);
        return buildReport(paper);
    }

    private List<Question> selectQuestions(Long userId, String subject, Long knowledgePointId, int count) {
        List<Question> all = new ArrayList<>(questionMapper.selectPublishedBySubject(subject));
        if (all.isEmpty()) {
            throw new BizException(409, "该科目暂无已发布题目");
        }
        Set<Long> recent = new HashSet<>();
        LocalDateTime since = LocalDateTime.now(studyClock).minusDays(7);
        attemptMapper.selectRecentByUser(userId, since)
                .forEach(item -> recent.add(item.getQuestionId()));

        List<Question> preferredUnseen = new ArrayList<>();
        List<Question> preferredSeen = new ArrayList<>();
        List<Question> otherUnseen = new ArrayList<>();
        List<Question> otherSeen = new ArrayList<>();
        for (Question question : all) {
            boolean preferred = knowledgePointId != null
                    && questionKpMapper.selectPrimaryKpIds(question.getId()).contains(knowledgePointId);
            boolean seen = recent.contains(question.getId());
            if (preferred && !seen) preferredUnseen.add(question);
            else if (preferred) preferredSeen.add(question);
            else if (!seen) otherUnseen.add(question);
            else otherSeen.add(question);
        }
        Collections.shuffle(preferredUnseen);
        Collections.shuffle(preferredSeen);
        Collections.shuffle(otherUnseen);
        Collections.shuffle(otherSeen);
        List<Question> ordered = new ArrayList<>(count);
        for (List<Question> group : List.of(preferredUnseen, preferredSeen, otherUnseen, otherSeen)) {
            for (Question question : group) {
                if (ordered.size() >= count) break;
                if (!ordered.contains(question)) ordered.add(question);
            }
        }
        return ordered;
    }

    private Map<Long, String> normalizeAnswers(SubmitMockPaperRequest request,
                                               List<MockPaperQuestion> rows) {
        Map<Long, String> result = new LinkedHashMap<>();
        Set<Long> allowed = new HashSet<>();
        rows.forEach(row -> allowed.add(row.getQuestionId()));
        List<SubmitMockPaperRequest.Answer> submitted =
                request == null || request.answers() == null ? List.of() : request.answers();
        for (SubmitMockPaperRequest.Answer item : submitted) {
            if (item == null || item.questionId() == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "提交的答案缺少题号");
            }
            if (!allowed.contains(item.questionId())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "提交了不属于本卷的题目");
            }
            if (result.containsKey(item.questionId())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "同一道题不能重复提交");
            }
            result.put(item.questionId(), item.answer() == null ? "" : item.answer().trim());
        }
        return result;
    }

    private void writeAttemptAndLearningEvent(Long userId, Long paperId, Question question,
                                              String answer, boolean correct, LocalDateTime now) {
        QuestionAttempt attempt = new QuestionAttempt();
        attempt.setUserId(userId);
        attempt.setQuestionId(question.getId());
        attempt.setAnswer(answer);
        attempt.setCorrect(correct);
        attempt.setStatus("SUBMITTED");
        attempt.setStartedAt(now);
        attempt.setSubmittedAt(now);
        attempt.setDurationSeconds(0);
        attempt.setSource("MOCK");
        attempt.setSourceRefId(paperId);
        attempt.setMastered(false);
        attempt.setLastWrongAt(correct ? null : now);
        attemptMapper.insert(attempt);

        Long knowledgePointId = primaryPoint(question.getId()).id();
        if (knowledgePointId == null) {
            return;
        }
        LearningEventType type = correct
                ? LearningEventType.EXERCISE_CORRECT : LearningEventType.EXERCISE_WRONG;
        BigDecimal value = correct
                ? ("MEDIUM".equals(question.getDifficulty()) || "HARD".equals(question.getDifficulty())
                    ? CORRECT_HARD_DELTA : CORRECT_EASY_DELTA)
                : null;
        LearningEventCommand command = new LearningEventCommand(
                userId, type.name(), LearningSourceType.ATTEMPT.name(), attempt.getId(), null,
                knowledgePointId, question.getDifficulty(), null, value,
                attempt.getId() + ":" + type.name(), now);
        LearningEventService.RecordResult recorded = learningEventService.record(command);
        knowledgeStateService.apply(userId, recorded.event(), recorded.created());
    }

    private MockPaperReport buildReport(MockPaper paper) {
        List<MockPaperQuestion> rows = paperQuestionMapper.selectByPaperId(paper.getId());
        List<MockPaperReport.QuestionResult> details = new ArrayList<>();
        Map<Long, MockPaperReport.WeakPoint> weak = new LinkedHashMap<>();
        int correctCount = 0;
        for (MockPaperQuestion row : rows) {
            Question question = questionMapper.selectById(row.getQuestionId());
            if (question == null) continue;
            KnowledgePointBrief point = primaryPoint(question.getId());
            boolean correct = Boolean.TRUE.equals(row.getCorrect());
            if (correct) correctCount += 1;
            details.add(new MockPaperReport.QuestionResult(
                    question.getId(), row.getSeq(), question.getStem(), row.getUserAnswer(), correct,
                    question.getAnswer(), question.getExplanation(), point.id(), point.name()));
            if (!correct && point.id() != null) {
                MockPaperReport.WeakPoint old = weak.get(point.id());
                weak.put(point.id(), new MockPaperReport.WeakPoint(
                        point.id(), point.name(), old == null ? 1 : old.wrongCount() + 1));
            }
        }
        return new MockPaperReport(paper.getId(), paper.getTitle(), paper.getScore(),
                paper.getTotalScore(), correctCount, paper.getQuestionCount(), details,
                new ArrayList<>(weak.values()));
    }

    private MockPaper requireOwned(Long userId, Long paperId) {
        MockPaper paper = paperId == null ? null : paperMapper.selectById(paperId);
        if (paper == null) {
            throw new BizException(404, "模拟卷不存在");
        }
        if (!paper.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问这份模拟卷");
        }
        return paper;
    }

    private MockPaperSummary toSummary(MockPaper paper) {
        return new MockPaperSummary(paper.getId(), paper.getTitle(), paper.getSubject(), paper.getStatus(),
                paper.getQuestionCount(), paper.getScore(), paper.getTotalScore(),
                StudyTimeUtils.toOffset(paper.getSubmittedAt()));
    }

    private KnowledgePointBrief primaryPoint(Long questionId) {
        List<Long> ids = questionKpMapper.selectPrimaryKpIds(questionId);
        for (Long id : ids) {
            KnowledgePoint point = knowledgePointMapper.selectById(id);
            if (point != null) return new KnowledgePointBrief(point.getId(), point.getName());
        }
        return new KnowledgePointBrief(null, "");
    }

    private Map<String, String> parseOptions(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            Map<String, String> parsed = objectMapper.readValue(json,
                    new TypeReference<LinkedHashMap<String, String>>() {
                    });
            return parsed == null ? Map.of() : parsed;
        } catch (Exception error) {
            log.debug("模拟卷选项 JSON 解析失败：{}", error.getMessage());
            return Map.of();
        }
    }

    private static List<BigDecimal> allocateScores(int count) {
        BigDecimal base = FULL_SCORE.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
        List<BigDecimal> scores = new ArrayList<>();
        BigDecimal used = BigDecimal.ZERO;
        for (int index = 0; index < count; index++) {
            BigDecimal value = index == count - 1 ? FULL_SCORE.subtract(used) : base;
            scores.add(value);
            used = used.add(value);
        }
        return scores;
    }

    private record KnowledgePointBrief(Long id, String name) {
    }
}
