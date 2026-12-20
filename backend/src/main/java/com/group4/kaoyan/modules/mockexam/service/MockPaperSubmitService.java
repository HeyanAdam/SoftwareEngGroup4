package com.group4.kaoyan.modules.mockexam.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.constant.LearningSourceType;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.mockexam.constant.MockExamConstants;
import com.group4.kaoyan.modules.mockexam.constant.MockPaperStatus;
import com.group4.kaoyan.modules.mockexam.dto.SubmitPaperRequest;
import com.group4.kaoyan.modules.mockexam.dto.SubmitPaperResult;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperMapper;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperQuestionMapper;
import com.group4.kaoyan.modules.question.constant.AttemptStatus;
import com.group4.kaoyan.modules.question.entity.QuestionAttempt;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import com.group4.kaoyan.modules.question.service.QuestionPracticeService;
import com.group4.kaoyan.modules.today.service.TodayCacheEvictor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 交卷与判分（手册 §7.2 的 8 步）。
 *
 * <p>整场交卷在一个事务内完成：锁卷校验 → 校验答案归属 → 逐题判分 →
 * 更新明细 → 写答题记录（source=MOCK，source_ref_id=paperId）→ 更新卷状态与分数 →
 * 触发知识点状态回写 → 提交 → 事务提交后失效今日页缓存。</p>
 *
 * <p>判分口径直接复用 {@link QuestionPracticeService#judge}，不复制第二套规则；
 * 学习事件沿用 ATTEMPT 来源，sourceId 指向本场模考写入的答题记录。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MockPaperSubmitService {

    private static final BigDecimal CORRECT_EASY_DELTA = new BigDecimal("0.10");
    private static final BigDecimal CORRECT_HARD_DELTA = new BigDecimal("0.20");

    private final MockPaperQueryService queryService;
    private final MockPaperMapper paperMapper;
    private final MockPaperQuestionMapper paperQuestionMapper;
    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final QuestionAttemptMapper attemptMapper;
    private final LearningEventService learningEventService;
    private final KnowledgeStateService knowledgeStateService;
    private final TodayCacheEvictor todayCacheEvictor;
    private final Clock studyClock;

    @Transactional(rollbackFor = Exception.class)
    public SubmitPaperResult submit(Long userId, Long paperId, SubmitPaperRequest req) {
        MockPaper paper = queryService.requireOwned(userId, paperId);
        List<MockPaperQuestion> rows = paperQuestionMapper.selectByPaperId(paperId);
        if (rows.isEmpty()) {
            throw new BizException(404, "试卷暂无题目");
        }
        Map<Long, String> submitted = toAnswerMap(req, rows);

        // 已交卷：答案一致直接返回上次结果，不一致返回 409；两种都绝不写第二组答题记录
        if (MockPaperStatus.SCORED.name().equals(paper.getStatus())) {
            if (answersMatch(rows, submitted)) {
                return toResult(paper);
            }
            throw new BizException(409, "试卷已交卷，本次答案与已提交答案不一致");
        }
        if (!MockPaperStatus.ANSWERING.name().equals(paper.getStatus())) {
            throw new BizException(409, "试卷当前状态不允许交卷");
        }

        LocalDateTime now = LocalDateTime.now(studyClock);
        LocalDateTime startedAt = paper.getStartedAt() == null ? now : paper.getStartedAt();
        int duration = (int) Math.max(0, Duration.between(startedAt, now).getSeconds());

        BigDecimal score = BigDecimal.ZERO;
        int correctCount = 0;
        List<QuestionAttempt> attempts = new ArrayList<>(rows.size());

        for (MockPaperQuestion row : rows) {
            Question question = questionMapper.selectById(row.getQuestionId());
            if (question == null) {
                // 题目被删除时跳过，避免整场交卷失败
                continue;
            }
            String answer = submitted.get(row.getQuestionId());
            boolean correct = QuestionPracticeService.judge(
                    answer, question.getAnswer(), question.getType());
            paperQuestionMapper.updateAnswer(paperId, question.getId(), answer, correct ? 1 : 0);
            if (correct) {
                score = score.add(row.getScore());
                correctCount++;
            }
            attempts.add(buildAttempt(userId, paperId, question, answer, correct, startedAt, now, duration));
        }

        for (QuestionAttempt attempt : attempts) {
            attemptMapper.insert(attempt);
        }

        if (paperMapper.markScored(paperId, userId, score, correctCount, now) == 0) {
            throw new BizException(409, "试卷已交卷");
        }

        for (QuestionAttempt attempt : attempts) {
            recordLearningEvent(userId, attempt, now);
        }

        // 交卷改变错题与掌握度：事务提交后失效今日页缓存
        todayCacheEvictor.evictAfterCommit(userId);

        paper.setStatus(MockPaperStatus.SCORED.name());
        paper.setScore(score);
        paper.setCorrectCount(correctCount);
        paper.setSubmittedAt(now);
        return toResult(paper);
    }

    private QuestionAttempt buildAttempt(Long userId, Long paperId, Question question, String answer,
                                         boolean correct, LocalDateTime startedAt,
                                         LocalDateTime submittedAt, int duration) {
        QuestionAttempt attempt = new QuestionAttempt();
        attempt.setUserId(userId);
        attempt.setQuestionId(question.getId());
        attempt.setAnswer(answer);
        attempt.setCorrect(correct);
        attempt.setStatus(AttemptStatus.SUBMITTED.name());
        attempt.setStartedAt(startedAt);
        attempt.setSubmittedAt(submittedAt);
        attempt.setDurationSeconds(duration);
        attempt.setSource(MockExamConstants.SOURCE_MOCK);
        attempt.setSourceRefId(paperId);
        attempt.setMastered(false);
        attempt.setLastWrongAt(correct ? null : submittedAt);
        return attempt;
    }

    /** 学习事件与知识点状态回写沿用练习链路同一机制，不另算一套掌握度。 */
    private void recordLearningEvent(Long userId, QuestionAttempt attempt, LocalDateTime now) {
        Long kpId = primaryKpId(attempt.getQuestionId());
        if (kpId == null) {
            return;
        }
        Question question = questionMapper.selectById(attempt.getQuestionId());
        String difficulty = question == null ? null : question.getDifficulty();
        LearningEventType type = Boolean.TRUE.equals(attempt.getCorrect())
                ? LearningEventType.EXERCISE_CORRECT : LearningEventType.EXERCISE_WRONG;
        BigDecimal value = Boolean.TRUE.equals(attempt.getCorrect())
                ? (isHard(difficulty) ? CORRECT_HARD_DELTA : CORRECT_EASY_DELTA)
                : null;
        LearningEventCommand cmd = new LearningEventCommand(userId, type.name(),
                LearningSourceType.ATTEMPT.name(), attempt.getId(), null, kpId, difficulty, null, value,
                attempt.getId() + ":" + type.name(), now);
        LearningEventService.RecordResult recorded = learningEventService.record(cmd);
        knowledgeStateService.apply(userId, recorded.event(), recorded.created());
    }

    private Map<Long, String> toAnswerMap(SubmitPaperRequest req, List<MockPaperQuestion> rows) {
        Set<Long> paperQuestionIds = rows.stream()
                .map(MockPaperQuestion::getQuestionId)
                .collect(Collectors.toSet());
        Map<Long, String> answers = new LinkedHashMap<>();
        if (req == null || req.answers() == null) {
            return answers;
        }
        for (SubmitPaperRequest.AnswerItem item : req.answers()) {
            if (item == null || item.questionId() == null) {
                throw new BizException(ErrorCode.PARAM_INVALID, "answers 中存在缺少 questionId 的项");
            }
            if (!paperQuestionIds.contains(item.questionId())) {
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "题目不属于本试卷：" + item.questionId());
            }
            answers.put(item.questionId(), item.answer());
        }
        return answers;
    }

    private boolean answersMatch(List<MockPaperQuestion> rows, Map<Long, String> submitted) {
        for (MockPaperQuestion row : rows) {
            String before = row.getUserAnswer() == null ? "" : row.getUserAnswer().trim();
            String now = submitted.get(row.getQuestionId());
            if (!Objects.equals(before, now == null ? "" : now.trim())) {
                return false;
            }
        }
        return true;
    }

    private Long primaryKpId(Long questionId) {
        List<Long> ids = questionKpMapper.selectPrimaryKpIds(questionId);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private boolean isHard(String difficulty) {
        return "MEDIUM".equals(difficulty) || "HARD".equals(difficulty);
    }

    private SubmitPaperResult toResult(MockPaper paper) {
        return new SubmitPaperResult(paper.getId(), paper.getStatus(), paper.getScore(),
                paper.getTotalScore(), paper.getCorrectCount(), paper.getQuestionCount());
    }
}
