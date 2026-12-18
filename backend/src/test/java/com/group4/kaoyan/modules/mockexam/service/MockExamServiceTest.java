package com.group4.kaoyan.modules.mockexam.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperDetail;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperReport;
import com.group4.kaoyan.modules.mockexam.dto.SubmitMockPaperRequest;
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

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("学生模考")
class MockExamServiceTest {

    private static final Long USER_ID = 10001L;
    private static final Long PAPER_ID = 70L;
    private static final Long Q1 = 101L;
    private static final Long Q2 = 102L;
    private static final Long KP1 = 5L;
    private static final Long KP2 = 6L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 10, 0);

    private MockPaperMapper paperMapper;
    private MockPaperQuestionMapper paperQuestionMapper;
    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private QuestionAttemptMapper attemptMapper;
    private LearningEventService learningEventService;
    private MockExamService service;
    private MockPaper paper;
    private List<MockPaperQuestion> rows;

    @BeforeEach
    void setUp() {
        paperMapper = mock(MockPaperMapper.class);
        paperQuestionMapper = mock(MockPaperQuestionMapper.class);
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        attemptMapper = mock(QuestionAttemptMapper.class);
        learningEventService = mock(LearningEventService.class);
        KnowledgeStateService knowledgeStateService = mock(KnowledgeStateService.class);
        TodayCacheEvictor cacheEvictor = mock(TodayCacheEvictor.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new MockExamService(paperMapper, paperQuestionMapper, questionMapper,
                questionKpMapper, knowledgePointMapper, attemptMapper, learningEventService,
                knowledgeStateService, cacheEvictor, new ObjectMapper(), clock);

        paper = new MockPaper();
        paper.setId(PAPER_ID);
        paper.setUserId(USER_ID);
        paper.setTitle("专业课模拟卷");
        paper.setSubject("专业课");
        paper.setQuestionCount(2);
        paper.setTotalScore(new BigDecimal("100.00"));
        paper.setStatus(MockExamService.STATUS_CREATED);

        rows = List.of(row(1L, Q1, 1, "50.00"), row(2L, Q2, 2, "50.00"));
        when(paperMapper.selectById(PAPER_ID)).thenReturn(paper);
        when(paperMapper.selectByIdForUpdate(PAPER_ID)).thenReturn(paper);
        when(paperQuestionMapper.selectByPaperId(PAPER_ID)).thenReturn(rows);
        when(questionMapper.selectById(Q1)).thenReturn(question(Q1, "A", "第一题解析"));
        when(questionMapper.selectById(Q2)).thenReturn(question(Q2, "B", "第二题解析"));
        when(questionKpMapper.selectPrimaryKpIds(Q1)).thenReturn(List.of(KP1));
        when(questionKpMapper.selectPrimaryKpIds(Q2)).thenReturn(List.of(KP2));
        when(knowledgePointMapper.selectById(KP1)).thenReturn(point(KP1, "知识点一"));
        when(knowledgePointMapper.selectById(KP2)).thenReturn(point(KP2, "知识点二"));
        when(learningEventService.record(any()))
                .thenReturn(new LearningEventService.RecordResult(new LearningEvent(), true));
        when(knowledgeStateService.apply(anyLong(), any(), anyBoolean())).thenReturn(null);
    }

    @Test
    @DisplayName("未交卷详情不返回正确答案与解析")
    void detailHidesAnswersBeforeSubmit() {
        MockPaperDetail detail = service.detail(USER_ID, PAPER_ID);

        assertEquals(2, detail.questions().size());
        assertNull(detail.questions().get(0).correctAnswer());
        assertNull(detail.questions().get(0).explanation());
        assertNull(detail.questions().get(0).correct());
    }

    @Test
    @DisplayName("同步交卷计算分数，并将两道题的尝试都标记为 MOCK 来源")
    void submitScoresAndFeedsWrongBook() {
        MockPaperReport report = service.submit(USER_ID, PAPER_ID, new SubmitMockPaperRequest(List.of(
                new SubmitMockPaperRequest.Answer(Q1, "A"),
                new SubmitMockPaperRequest.Answer(Q2, "A"))));

        assertEquals(0, new BigDecimal("50.00").compareTo(report.score()));
        assertEquals(1, report.correctCount());
        assertFalse(report.details().get(1).correct());
        assertEquals(1, report.weakPoints().size());
        assertEquals(KP2, report.weakPoints().get(0).knowledgePointId());

        ArgumentCaptor<QuestionAttempt> captor = ArgumentCaptor.forClass(QuestionAttempt.class);
        verify(attemptMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertTrue(captor.getAllValues().stream().allMatch(item -> "MOCK".equals(item.getSource())));
        assertTrue(captor.getAllValues().stream().allMatch(item -> PAPER_ID.equals(item.getSourceRefId())));
        assertEquals(Boolean.FALSE, captor.getAllValues().get(1).getCorrect());
        assertEquals(MockExamService.STATUS_SCORED, paper.getStatus());
    }

    private static MockPaperQuestion row(Long id, Long questionId, int seq, String score) {
        MockPaperQuestion row = new MockPaperQuestion();
        row.setId(id);
        row.setPaperId(PAPER_ID);
        row.setQuestionId(questionId);
        row.setSeq(seq);
        row.setScore(new BigDecimal(score));
        return row;
    }

    private static Question question(Long id, String answer, String explanation) {
        Question question = new Question();
        question.setId(id);
        question.setQuestionCode("Q_" + id);
        question.setSubject("专业课");
        question.setType("SINGLE_CHOICE");
        question.setDifficulty("EASY");
        question.setStem("第 " + id + " 题");
        question.setOptionsJson("{\"A\":\"选项 A\",\"B\":\"选项 B\"}");
        question.setAnswer(answer);
        question.setExplanation(explanation);
        return question;
    }

    private static KnowledgePoint point(Long id, String name) {
        KnowledgePoint point = new KnowledgePoint();
        point.setId(id);
        point.setName(name);
        return point;
    }
}
