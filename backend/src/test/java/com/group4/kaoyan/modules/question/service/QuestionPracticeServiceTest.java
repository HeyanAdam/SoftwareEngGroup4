package com.group4.kaoyan.modules.question.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.question.dto.PracticeBankView;
import com.group4.kaoyan.modules.question.dto.QuestionPracticeVO;
import com.group4.kaoyan.modules.question.dto.StartAttemptRequest;
import com.group4.kaoyan.modules.question.dto.StartAttemptResult;
import com.group4.kaoyan.modules.question.dto.SubmitAttemptResult;
import com.group4.kaoyan.modules.question.entity.QuestionAttempt;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import com.group4.kaoyan.modules.recommendation.mapper.RecommendationMapper;
import com.group4.kaoyan.modules.studyplan.mapper.StudyTaskMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("题目练习")
class QuestionPracticeServiceTest {

    private static final Long USER_ID = 10001L;
    private static final Long OTHER_USER = 20002L;
    private static final Long QUESTION_ID = 30L;
    private static final Long KP_ID = 5L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 10, 0);

    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private QuestionAttemptMapper attemptMapper;
    private RecommendationMapper recommendationMapper;
    private StudyTaskMapper studyTaskMapper;
    private LearningEventService learningEventService;
    private KnowledgeStateService knowledgeStateService;
    private com.group4.kaoyan.modules.today.service.TodayCacheEvictor todayCacheEvictor;
    private QuestionPracticeService service;

    @BeforeEach
    void setUp() {
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        attemptMapper = mock(QuestionAttemptMapper.class);
        recommendationMapper = mock(RecommendationMapper.class);
        studyTaskMapper = mock(StudyTaskMapper.class);
        learningEventService = mock(LearningEventService.class);
        knowledgeStateService = mock(KnowledgeStateService.class);
        todayCacheEvictor = mock(com.group4.kaoyan.modules.today.service.TodayCacheEvictor.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new QuestionPracticeService(questionMapper, questionKpMapper, knowledgePointMapper,
                attemptMapper, recommendationMapper, studyTaskMapper, learningEventService,
                knowledgeStateService, todayCacheEvictor,
                new ObjectMapper(), clock);

        when(questionMapper.selectById(QUESTION_ID)).thenReturn(question());
        when(questionKpMapper.selectPrimaryKpIds(QUESTION_ID)).thenReturn(List.of(KP_ID));
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(KP_ID);
        kp.setName("全概率公式");
        when(knowledgePointMapper.selectById(KP_ID)).thenReturn(kp);
    }

    @Test
    @DisplayName("取题返回选项与知识点,不包含答案/解析")
    void practiceHidesAnswer() {
        QuestionPracticeVO vo = service.practice(QUESTION_ID);

        assertEquals("题干", vo.stem());
        assertEquals("选项A", vo.options().get("A"));
        assertEquals(1, vo.knowledgePoints().size());
        // VO 结构里没有 answer / explanation 字段
        assertThrows(NoSuchMethodException.class, () -> QuestionPracticeVO.class.getMethod("answer"));
        assertThrows(NoSuchMethodException.class, () -> QuestionPracticeVO.class.getMethod("explanation"));
    }

    @Test
    @DisplayName("未发布题目 → 404")
    void practiceRejectsUnpublished() {
        Question draft = question();
        draft.setPublishStatus("DRAFT");
        when(questionMapper.selectById(QUESTION_ID)).thenReturn(draft);

        BizException e = assertThrows(BizException.class, () -> service.practice(QUESTION_ID));
        assertEquals(404, e.getCode());
    }

    @Test
    @DisplayName("(userId,recommendationId) 重复开始 → 返回原 attempt")
    void startIsIdempotent() {
        com.group4.kaoyan.modules.recommendation.entity.UserRecommendation rec =
                new com.group4.kaoyan.modules.recommendation.entity.UserRecommendation();
        rec.setId(77L);
        rec.setUserId(USER_ID);
        rec.setStatus("ACCEPTED");
        when(recommendationMapper.selectById(77L)).thenReturn(rec);
        QuestionAttempt existing = attempt(9L, USER_ID, "STARTED");
        when(attemptMapper.selectByUserAndRecommendation(USER_ID, 77L)).thenReturn(existing);

        StartAttemptResult result = service.start(USER_ID,
                new StartAttemptRequest(QUESTION_ID, 77L, null));

        assertEquals(9L, result.attemptId());
        verify(attemptMapper, never()).insert(any());
    }

    @Test
    @DisplayName("普通刷题刷新页面 → 复用尚未提交的 attempt")
    void normalPracticeReusesOpenAttempt() {
        QuestionAttempt existing = attempt(18L, USER_ID, "STARTED");
        when(attemptMapper.selectOpenByUserAndQuestion(USER_ID, QUESTION_ID)).thenReturn(existing);

        StartAttemptResult result = service.start(USER_ID,
                new StartAttemptRequest(QUESTION_ID, null, null));

        assertEquals(18L, result.attemptId());
        verify(attemptMapper, never()).insert(any());
    }

    @Test
    @DisplayName("题库进度排除已提交题目，并返回第一道未答题")
    void bankProgressFindsNextUnansweredQuestion() {
        Question second = question();
        second.setId(40L);
        Question third = question();
        third.setId(50L);
        when(questionMapper.selectPublishedBySubject("数学一"))
                .thenReturn(List.of(third, question(), second));
        when(attemptMapper.selectSubmittedQuestionIds(USER_ID, "数学一"))
                .thenReturn(List.of(QUESTION_ID));

        PracticeBankView progress = service.bank(USER_ID, "数学一");

        assertEquals("数学一", progress.label());
        assertEquals(3, progress.total());
        assertEquals(1, progress.answered());
        assertEquals(40L, progress.nextQuestionId());
        assertFalse(progress.completed());
    }

    @Test
    @DisplayName("开始练习成功后失效今日页缓存（提交后执行）")
    void startEvictsTodayCache() {
        service.start(USER_ID, new StartAttemptRequest(QUESTION_ID, null, null));

        verify(todayCacheEvictor).evictAfterCommit(USER_ID);
    }

    @Test
    @DisplayName("重复提交 → 409")
    void submitTwiceRejected() {
        when(attemptMapper.selectById(9L)).thenReturn(attempt(9L, USER_ID, "SUBMITTED"));

        BizException e = assertThrows(BizException.class,
                () -> service.submit(USER_ID, 9L, "B"));
        assertEquals(409, e.getCode());
    }

    @Test
    @DisplayName("他人 attempt → 10009")
    void submitOtherUserRejected() {
        when(attemptMapper.selectById(9L)).thenReturn(attempt(9L, OTHER_USER, "STARTED"));

        BizException e = assertThrows(BizException.class,
                () -> service.submit(USER_ID, 9L, "B"));
        assertEquals(ErrorCode.NO_DATA_ACCESS, e.getCode());
    }

    @Test
    @DisplayName("答对 → 写 EXERCISE_CORRECT 并返回最新知识点状态")
    void submitCorrectWritesEventAndState() {
        QuestionAttempt attempt = attempt(9L, USER_ID, "STARTED");
        when(attemptMapper.selectById(9L)).thenReturn(attempt);
        when(attemptMapper.submit(any())).thenReturn(1);
        LearningEvent event = new LearningEvent();
        event.setKnowledgePointId(KP_ID);
        when(learningEventService.record(any()))
                .thenReturn(new LearningEventService.RecordResult(event, true));
        when(knowledgeStateService.apply(anyLong(), any(), eq(true)))
                .thenReturn(new KnowledgeStateView(new BigDecimal("0.40"), new BigDecimal("0.10"), 3, "针对练习"));

        SubmitAttemptResult result = service.submit(USER_ID, 9L, "b");

        assertTrue(result.correct());
        assertEquals("B", result.correctAnswer());
        assertNotNull(result.knowledgePointState());
        assertEquals(KP_ID, result.knowledgePointState().knowledgePointId());

        ArgumentCaptor<LearningEventCommand> captor = ArgumentCaptor.forClass(LearningEventCommand.class);
        verify(learningEventService).record(captor.capture());
        assertEquals(LearningEventType.EXERCISE_CORRECT.name(), captor.getValue().eventType());
        assertEquals(0, new BigDecimal("0.10").compareTo(captor.getValue().value()));
    }

    @Test
    @DisplayName("多选题答案与顺序无关")
    void multipleChoiceIgnoresOrder() {
        assertTrue(QuestionPracticeService.judge("b,a", "A,B", "MULTIPLE_CHOICE"));
        assertFalse(QuestionPracticeService.judge("A", "A,B", "MULTIPLE_CHOICE"));
    }

    @Test
    @DisplayName("判断题同义词归一化")
    void trueFalseNormalization() {
        assertTrue(QuestionPracticeService.judge("正确", "T", "TRUE_FALSE"));
        assertTrue(QuestionPracticeService.judge("×", "错误", "TRUE_FALSE"));
    }

    private Question question() {
        Question q = new Question();
        q.setId(QUESTION_ID);
        q.setQuestionCode("Q_MATH1_PROB_001_001");
        q.setSubject("数学一");
        q.setType("SINGLE_CHOICE");
        q.setDifficulty("EASY");
        q.setStem("题干");
        q.setOptionsJson("{\"A\":\"选项A\",\"B\":\"选项B\"}");
        q.setAnswer("B");
        q.setExplanation("解析");
        q.setReviewStatus("APPROVED");
        q.setPublishStatus("PUBLISHED");
        return q;
    }

    private QuestionAttempt attempt(Long id, Long userId, String status) {
        QuestionAttempt attempt = new QuestionAttempt();
        attempt.setId(id);
        attempt.setUserId(userId);
        attempt.setQuestionId(QUESTION_ID);
        attempt.setStatus(status);
        attempt.setStartedAt(NOW.minusMinutes(3));
        return attempt;
    }
}
