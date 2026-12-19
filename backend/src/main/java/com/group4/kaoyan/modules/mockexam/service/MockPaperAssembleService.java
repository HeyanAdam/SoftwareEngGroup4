package com.group4.kaoyan.modules.mockexam.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.mybatis.EntityTimestamps;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.mockexam.constant.MockExamConstants;
import com.group4.kaoyan.modules.mockexam.constant.MockPaperStatus;
import com.group4.kaoyan.modules.mockexam.dto.CreatePaperRequest;
import com.group4.kaoyan.modules.mockexam.dto.PaperDetailVO;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperMapper;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperQuestionMapper;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 组卷（手册 §6.2 的 11 步）。
 *
 * <p>只用题库中已发布题目，不新增题。knowledgePointId 只决定优先顺序，
 * 数量不足必须回落到同学科补齐，否则只按知识点抽题必然报题量不足。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MockPaperAssembleService {

    /** 近 7 天内做过的题降权。 */
    private static final int RECENT_DAYS = 7;
    /** 候选量低于「需求 × 该倍数」时跳过降权，避免可用题被压到不足。 */
    private static final int PENALTY_MIN_RATIO = 2;

    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final QuestionAttemptMapper attemptMapper;
    private final MockPaperMapper paperMapper;
    private final MockPaperQuestionMapper paperQuestionMapper;
    private final MockPaperQueryService queryService;
    private final Clock studyClock;

    @Transactional(rollbackFor = Exception.class)
    public PaperDetailVO assemble(Long userId, CreatePaperRequest req) {
        int count = validateRequest(req);
        String subject = req.subject().trim();

        List<Question> candidates = questionMapper.selectPublishedBySubject(subject);
        if (candidates.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该学科暂无可组卷题目：" + subject);
        }
        if (candidates.size() < count) {
            throw new BizException(ErrorCode.PARAM_INVALID, "题库不足：" + subject
                    + " 当前可组卷 " + candidates.size() + " 道，需要 " + count + " 道");
        }

        List<Question> picked = pick(candidates, req.knowledgePointId(), count, userId);

        LocalDateTime now = LocalDateTime.now(studyClock);
        MockPaper paper = new MockPaper();
        paper.setUserId(userId);
        paper.setTitle(subject + "模拟卷（" + (paperMapper.countByUser(userId) + 1) + "）");
        paper.setSubject(subject);
        paper.setKnowledgePointId(req.knowledgePointId());
        paper.setQuestionCount(count);
        paper.setTotalScore(MockExamConstants.TOTAL_SCORE);
        paper.setStatus(MockPaperStatus.ANSWERING.name());
        paper.setStartedAt(now);
        // 时间戳由应用侧显式赋值，与项目其他模块一致，不依赖数据库默认值
        EntityTimestamps.fillOnInsert(paper);
        paperMapper.insert(paper);

        BigDecimal[] scores = distributeScore(count);
        List<MockPaperQuestion> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            MockPaperQuestion row = new MockPaperQuestion();
            row.setPaperId(paper.getId());
            row.setQuestionId(picked.get(i).getId());
            row.setSeq(i + 1);
            row.setScore(scores[i]);
            rows.add(row);
        }
        paperQuestionMapper.insertBatch(rows);

        return queryService.detail(userId, paper.getId());
    }

    private int validateRequest(CreatePaperRequest req) {
        if (req == null || req.subject() == null || req.subject().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "subject 必填");
        }
        Integer count = req.questionCount();
        if (count == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "questionCount 必填");
        }
        if (count < MockExamConstants.MIN_QUESTION_COUNT || count > MockExamConstants.MAX_QUESTION_COUNT) {
            throw new BizException(ErrorCode.PARAM_INVALID, "questionCount 取值范围 "
                    + MockExamConstants.MIN_QUESTION_COUNT + "~" + MockExamConstants.MAX_QUESTION_COUNT);
        }
        return count;
    }

    /** 优先知识点 → 同学科补齐 → 近 7 天降权，各分组内随机。 */
    private List<Question> pick(List<Question> candidates, Long knowledgePointId, int count, Long userId) {
        Set<Long> kpQuestionIds = knowledgePointId == null
                ? Set.of()
                : new LinkedHashSet<>(questionKpMapper.selectQuestionIdsByKp(knowledgePointId));
        Set<Long> recentIds = recentQuestionIds(userId, candidates.size(), count);

        List<Question> preferredFresh = new ArrayList<>();
        List<Question> preferredRecent = new ArrayList<>();
        List<Question> otherFresh = new ArrayList<>();
        List<Question> otherRecent = new ArrayList<>();
        for (Question question : candidates) {
            boolean preferred = kpQuestionIds.contains(question.getId());
            boolean recent = recentIds.contains(question.getId());
            if (preferred && recent) {
                preferredRecent.add(question);
            } else if (preferred) {
                preferredFresh.add(question);
            } else if (recent) {
                otherRecent.add(question);
            } else {
                otherFresh.add(question);
            }
        }

        List<Question> pool = new ArrayList<>(candidates.size());
        pool.addAll(shuffled(preferredFresh));
        pool.addAll(shuffled(preferredRecent));
        pool.addAll(shuffled(otherFresh));
        pool.addAll(shuffled(otherRecent));
        return pool.size() <= count ? pool : new ArrayList<>(pool.subList(0, count));
    }

    /** 候选量不足「需求 × 2」时不降权，否则可能把可用题压到题量以下。 */
    private Set<Long> recentQuestionIds(Long userId, int candidateSize, int count) {
        if (candidateSize < count * PENALTY_MIN_RATIO) {
            return Set.of();
        }
        LocalDateTime since = LocalDateTime.now(studyClock).minusDays(RECENT_DAYS);
        Set<Long> ids = new HashSet<>();
        attemptMapper.selectRecentByUser(userId, since).forEach(a -> ids.add(a.getQuestionId()));
        return ids;
    }

    private List<Question> shuffled(List<Question> source) {
        List<Question> copy = new ArrayList<>(source);
        Collections.shuffle(copy);
        return copy;
    }

    /** 总分按题量均分，余额给最后一题，保证加总恰好等于满分。 */
    private BigDecimal[] distributeScore(int count) {
        BigDecimal total = MockExamConstants.TOTAL_SCORE;
        BigDecimal unit = total.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
        BigDecimal[] scores = new BigDecimal[count];
        BigDecimal used = BigDecimal.ZERO;
        for (int i = 0; i < count - 1; i++) {
            scores[i] = unit;
            used = used.add(unit);
        }
        scores[count - 1] = total.subtract(used);
        return scores;
    }
}
