package com.group4.kaoyan.modules.mockexam.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.mockexam.dto.SubmitPaperRequest;
import com.group4.kaoyan.modules.mockexam.dto.SubmitPaperResult;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperMapper;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperQuestionMapper;
import com.group4.kaoyan.modules.question.entity.QuestionAttempt;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import com.group4.kaoyan.modules.today.service.TodayCacheEvictor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("模考交卷判分")
class MockPaperSubmitServiceTest {

    private static final Long USER_ID = 10001L;
    private static final Long PAPER_ID = 500L;
    private static final Long KP_ID = 7L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 10, 0);

    private MockPaperQueryService queryService;
    private MockPaperMapper paperMapper;
    private MockPaperQuestionMapper paperQuestionMapper;
    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private QuestionAttemptMapper attemptMapper;
    private LearningEventService learningEventService;
    private KnowledgeStateService knowledgeStateService;
    private TodayCacheEvictor todayCacheEvictor;
    private MockPaperSubmitService service;

    @BeforeEach
    void setUp() {
        queryService = mock(MockPaperQueryService.class);
        paperMapper = mock(MockPaperMapper.class);
        paperQuestionMapper = mock(MockPaperQuestionMapper.class);
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        attemptMapper = mock(QuestionAttemptMapper.class);
        learningEventService = mock(LearningEventService.class);
        knowledgeStateService = mock(KnowledgeStateService.class);
        todayCacheEvictor = mock(TodayCacheEvictor.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new MockPaperSubmitService(queryService, paperMapper, paperQuestionMapper,
                questionMapper, questionKpMapper, attemptMapper, learningEventService,
                knowledgeStateService, todayCacheEvictor, clock);
    }

    @Test
    @DisplayName("正常交卷：逐题判分、写 5 条 MOCK 记录、更新卷状态并失效缓存")
    void submitScoresAndWritesAttempts() {
        stubAnsweringPaper();
        when(paperQuestionMapper.updateAnswer(anyLong(), anyLong(), any(), anyInt())).thenReturn(1);
        when(attemptMapper.insert(any(QuestionAttempt.class))).thenReturn(1);
        when(paperMapper.markScored(eq(PAPER_ID), eq(USER_ID), any(), anyInt(), any())).thenReturn(1);
        when(learningEventService.record(any()))
                .thenReturn(new LearningEventService.RecordResult(null, true));

        SubmitPaperResult result = service.submit(USER_ID, PAPER_ID, request("A", "A", "A", "A", "B"));

        assertEquals("SCORED", result.status());
        assertEquals(0, new BigDecimal("80.00").compareTo(result.score()));
        assertEquals(4, result.correctCount());

        List<QuestionAttempt> attempts = capturedAttempts();
        assertEquals(5, attempts.size());
        for (QuestionAttempt attempt : attempts) {
            assertEquals("MOCK", attempt.getSource());
            assertEquals(PAPER_ID, attempt.getSourceRefId(), "错题必须能溯源到试卷");
            assertEquals("SUBMITTED", attempt.getStatus());
            assertNotNull(attempt.getStartedAt());
            assertNotNull(attempt.getSubmittedAt());
        }
        long wrongCount = attempts.stream().filter(attempt -> !attempt.getCorrect()).count();
        assertEquals(1, wrongCount);
        QuestionAttempt wrong = attempts.stream()
                .filter(attempt -> !attempt.getCorrect()).findFirst().orElseThrow();
        assertNotNull(wrong.getLastWrongAt(), "答错必须写最近错误时间");
        assertTrue(attempts.stream()
                .filter(QuestionAttempt::getCorrect)
                .allMatch(attempt -> attempt.getLastWrongAt() == null));

        verify(paperMapper).markScored(eq(PAPER_ID), eq(USER_ID), any(), eq(4), any());
        verify(todayCacheEvictor).evictAfterCommit(USER_ID);
    }

    @Test
    @DisplayName("未作答的题按答错处理，不会因为缺项而中断交卷")
    void unansweredQuestionCountsAsWrong() {
        stubAnsweringPaper();
        when(paperQuestionMapper.updateAnswer(anyLong(), anyLong(), any(), anyInt())).thenReturn(1);
        when(attemptMapper.insert(any(QuestionAttempt.class))).thenReturn(1);
        when(paperMapper.markScored(eq(PAPER_ID), eq(USER_ID), any(), anyInt(), any())).thenReturn(1);
        when(learningEventService.record(any()))
                .thenReturn(new LearningEventService.RecordResult(null, true));

        SubmitPaperResult result = service.submit(USER_ID, PAPER_ID, request());

        assertEquals(0, result.correctCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(result.score()));
        assertNull(capturedAttempts().get(0).getAnswer());
    }

    @Test
    @DisplayName("重复交卷且答案一致：返回上次结果，不写第二组答题记录")
    void repeatedSubmitWithSameAnswersIsIdempotent() {
        when(queryService.requireOwned(USER_ID, PAPER_ID)).thenReturn(scoredPaper());
        stubPaperRows("A", "A", "A", "A", "B");

        SubmitPaperResult result = service.submit(USER_ID, PAPER_ID, request("A", "A", "A", "A", "B"));

        assertEquals(0, new BigDecimal("80.00").compareTo(result.score()));
        verify(attemptMapper, never()).insert(any(QuestionAttempt.class));
        verify(paperMapper, never()).markScored(anyLong(), anyLong(), any(), anyInt(), any());
    }

    @Test
    @DisplayName("重复交卷但答案不一致：返回 409，不写第二组答题记录")
    void repeatedSubmitWithDifferentAnswersConflicts() {
        when(queryService.requireOwned(USER_ID, PAPER_ID)).thenReturn(scoredPaper());
        stubPaperRows("A", "A", "A", "A", "B");

        BizException ex = assertThrows(BizException.class,
                () -> service.submit(USER_ID, PAPER_ID, request("A", "A", "A", "A", "A")));

        assertEquals(409, ex.getCode());
        verify(attemptMapper, never()).insert(any(QuestionAttempt.class));
    }

    @Test
    @DisplayName("答案里出现不属于本卷的题目时拒绝交卷")
    void rejectQuestionNotInPaper() {
        when(queryService.requireOwned(USER_ID, PAPER_ID)).thenReturn(answeringPaper());
        stubPaperRows("A", "A", "A", "A", "B");

        SubmitPaperRequest req = new SubmitPaperRequest(List.of(
                new SubmitPaperRequest.AnswerItem(1L, "A"),
                new SubmitPaperRequest.AnswerItem(999L, "A")));

        BizException ex = assertThrows(BizException.class,
                () -> service.submit(USER_ID, PAPER_ID, req));

        assertEquals(ErrorCode.PARAM_INVALID, ex.getCode());
        verify(attemptMapper, never()).insert(any(QuestionAttempt.class));
    }

    @Test
    @DisplayName("并发下试卷已被抢先判分时返回 409，避免写入第二份分数")
    void conflictWhenPaperAlreadyScoredByOthers() {
        stubAnsweringPaper();
        when(paperQuestionMapper.updateAnswer(anyLong(), anyLong(), any(), anyInt())).thenReturn(1);
        when(attemptMapper.insert(any(QuestionAttempt.class))).thenReturn(1);
        when(paperMapper.markScored(anyLong(), anyLong(), any(), anyInt(), any())).thenReturn(0);

        BizException ex = assertThrows(BizException.class,
                () -> service.submit(USER_ID, PAPER_ID, request("A", "A", "A", "A", "A")));

        assertEquals(409, ex.getCode());
    }

    @Test
    @DisplayName("试卷状态不是 ANSWERING 时拒绝交卷")
    void rejectPaperInIllegalStatus() {
        MockPaper created = answeringPaper();
        created.setStatus("CREATED");
        when(queryService.requireOwned(USER_ID, PAPER_ID)).thenReturn(created);
        stubPaperRows("A", "A", "A", "A", "B");

        BizException ex = assertThrows(BizException.class,
                () -> service.submit(USER_ID, PAPER_ID, request("A", "A", "A", "A", "A")));

        assertEquals(409, ex.getCode());
    }

    @Test
    @DisplayName("交卷方法声明 @Transactional，整场写入在同一个事务内（手册 §10.2）")
    void submitIsTransactional() throws NoSuchMethodException {
        Method method = MockPaperSubmitService.class.getMethod(
                "submit", Long.class, Long.class, SubmitPaperRequest.class);
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertNotNull(transactional, "交卷必须带 @Transactional，否则半场写入无法回滚");
        assertEquals(org.springframework.transaction.annotation.Isolation.DEFAULT, transactional.isolation());
    }

    @Test
    @DisplayName("中途写答题记录失败时异常上抛，交给事务整体回滚")
    void propagateFailureSoTransactionRollsBack() {
        stubAnsweringPaper();
        when(paperQuestionMapper.updateAnswer(anyLong(), anyLong(), any(), anyInt())).thenReturn(1);
        when(attemptMapper.insert(any(QuestionAttempt.class)))
                .thenThrow(new RuntimeException("insert failed"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.submit(USER_ID, PAPER_ID, request("A", "A", "A", "A", "A")));

        assertEquals("insert failed", ex.getMessage());
        verify(paperMapper, never()).markScored(anyLong(), anyLong(), any(), anyInt(), any());
        verify(todayCacheEvictor, never()).evictAfterCommit(USER_ID);
    }

    private void stubAnsweringPaper() {
        when(queryService.requireOwned(USER_ID, PAPER_ID)).thenReturn(answeringPaper());
        stubPaperRows("A", "A", "A", "A", "B");
        when(questionKpMapper.selectPrimaryKpIds(anyLong())).thenReturn(List.of(KP_ID));
    }

    /** 先构造题干、再分别 stub，避免嵌套 stubbing */
    private void stubPaperRows(String... userAnswers) {
        List<MockPaperQuestion> paperRows = rows(userAnswers);
        stubQuestions();
        when(paperQuestionMapper.selectByPaperId(PAPER_ID)).thenReturn(paperRows);
    }

    private void stubQuestions() {
        for (int i = 0; i < 5; i++) {
            Question question = new Question();
            question.setId((long) (i + 1));
            question.setType("SINGLE_CHOICE");
            question.setAnswer("A");
            question.setDifficulty("EASY");
            question.setStem("第 " + (i + 1) + " 题");
            when(questionMapper.selectById((long) (i + 1))).thenReturn(question);
        }
    }

    private List<QuestionAttempt> capturedAttempts() {
        ArgumentCaptor<QuestionAttempt> captor = ArgumentCaptor.forClass(QuestionAttempt.class);
        verify(attemptMapper, times(5)).insert(captor.capture());
        return captor.getAllValues();
    }

    private MockPaper answeringPaper() {
        MockPaper paper = basePaper();
        paper.setStatus("ANSWERING");
        return paper;
    }

    private MockPaper scoredPaper() {
        MockPaper paper = basePaper();
        paper.setStatus("SCORED");
        paper.setScore(new BigDecimal("80.00"));
        paper.setCorrectCount(4);
        return paper;
    }

    private MockPaper basePaper() {
        MockPaper paper = new MockPaper();
        paper.setId(PAPER_ID);
        paper.setUserId(USER_ID);
        paper.setTitle("专业课模拟卷（第 1 套）");
        paper.setSubject("专业课");
        paper.setQuestionCount(5);
        paper.setTotalScore(new BigDecimal("100.00"));
        paper.setStartedAt(NOW.minusMinutes(30));
        return paper;
    }

    /** 5 道单选，正确答案都是 A；用户答案按传入序列写入 */
    private List<MockPaperQuestion> rows(String... userAnswers) {
        List<MockPaperQuestion> rows = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            MockPaperQuestion row = new MockPaperQuestion();
            row.setPaperId(PAPER_ID);
            row.setQuestionId((long) (i + 1));
            row.setSeq(i + 1);
            row.setScore(new BigDecimal("20.00"));
            row.setUserAnswer(userAnswers.length > i ? userAnswers[i] : null);
            rows.add(row);
        }
        return rows;
    }

    private SubmitPaperRequest request(String... answers) {
        List<SubmitPaperRequest.AnswerItem> items = new ArrayList<>();
        for (int i = 0; i < answers.length; i++) {
            items.add(new SubmitPaperRequest.AnswerItem((long) (i + 1), answers[i]));
        }
        return new SubmitPaperRequest(items);
    }
}