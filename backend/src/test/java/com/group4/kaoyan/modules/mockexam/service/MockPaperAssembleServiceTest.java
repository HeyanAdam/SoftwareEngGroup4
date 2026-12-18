package com.group4.kaoyan.modules.mockexam.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.mockexam.dto.CreatePaperRequest;
import com.group4.kaoyan.modules.mockexam.dto.PaperDetailVO;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperMapper;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperQuestionMapper;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("模考组卷")
class MockPaperAssembleServiceTest {

    private static final Long USER_ID = 10001L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 9, 0);

    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private QuestionAttemptMapper attemptMapper;
    private MockPaperMapper paperMapper;
    private MockPaperQuestionMapper paperQuestionMapper;
    private MockPaperQueryService queryService;
    private MockPaperAssembleService service;

    @BeforeEach
    void setUp() {
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        attemptMapper = mock(QuestionAttemptMapper.class);
        paperMapper = mock(MockPaperMapper.class);
        paperQuestionMapper = mock(MockPaperQuestionMapper.class);
        queryService = mock(MockPaperQueryService.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new MockPaperAssembleService(questionMapper, questionKpMapper, attemptMapper,
                paperMapper, paperQuestionMapper, queryService, clock);
    }

    @Test
    @DisplayName("题量低于 5 或高于 10 时拒绝组卷")
    void rejectIllegalQuestionCount() {
        BizException low = assertThrows(BizException.class,
                () -> service.assemble(USER_ID, new CreatePaperRequest("专业课", null, 4)));
        assertEquals(ErrorCode.PARAM_INVALID, low.getCode());

        BizException high = assertThrows(BizException.class,
                () -> service.assemble(USER_ID, new CreatePaperRequest("专业课", null, 11)));
        assertEquals(ErrorCode.PARAM_INVALID, high.getCode());

        verify(questionMapper, never()).selectPublishedBySubject(anyString());
    }

    @Test
    @DisplayName("学科为空时拒绝组卷")
    void rejectBlankSubject() {
        BizException ex = assertThrows(BizException.class,
                () -> service.assemble(USER_ID, new CreatePaperRequest("  ", null, 5)));
        assertEquals(ErrorCode.PARAM_INVALID, ex.getCode());
    }

    @Test
    @DisplayName("学科下没有已发布题目时返回业务错误")
    void rejectSubjectWithoutQuestions() {
        when(questionMapper.selectPublishedBySubject("数学一")).thenReturn(List.of());

        BizException ex = assertThrows(BizException.class,
                () -> service.assemble(USER_ID, new CreatePaperRequest("数学一", null, 5)));
        assertEquals(ErrorCode.PARAM_INVALID, ex.getCode());
        assertTrue(ex.getMessage().contains("暂无可组卷题目"));
        verify(paperMapper, never()).insert(any(MockPaper.class));
    }

    @Test
    @DisplayName("题库数量不足所需题量时返回业务错误")
    void rejectInsufficientQuestionBank() {
        when(questionMapper.selectPublishedBySubject("专业课"))
                .thenReturn(questions(5));

        BizException ex = assertThrows(BizException.class,
                () -> service.assemble(USER_ID, new CreatePaperRequest("专业课", null, 6)));
        assertEquals(ErrorCode.PARAM_INVALID, ex.getCode());
        assertTrue(ex.getMessage().contains("题库不足"));
        verify(paperMapper, never()).insert(any(MockPaper.class));
    }

    @Test
    @DisplayName("知识点优先：题库 8 道、该知识点仅 3 道，仍能凑满 5 道且全部来自题库")
    void preferKnowledgePointThenFillWithSameSubject() {
        when(questionMapper.selectPublishedBySubject("专业课")).thenReturn(questions(8));
        when(questionKpMapper.selectQuestionIdsByKp(7L)).thenReturn(List.of(1L, 2L, 3L));
        when(attemptMapper.selectRecentByUser(anyLong(), any())).thenReturn(List.of());
        stubInsert();

        service.assemble(USER_ID, new CreatePaperRequest("专业课", 7L, 5));

        List<MockPaperQuestion> rows = capturedRows();
        assertEquals(5, rows.size());
        Set<Long> picked = new HashSet<>();
        for (MockPaperQuestion row : rows) {
            picked.add(row.getQuestionId());
        }
        assertEquals(5, picked.size(), "同卷不允许出现重复题目");
        assertTrue(picked.containsAll(List.of(1L, 2L, 3L)), "知识点下的题目应被优先选中");
    }

    @Test
    @DisplayName("题目顺序从 1 连续编号，每题分值加总等于满分")
    void assignSequenceAndScore() {
        when(questionMapper.selectPublishedBySubject("专业课")).thenReturn(questions(5));
        when(questionKpMapper.selectQuestionIdsByKp(7L)).thenReturn(List.of());
        when(attemptMapper.selectRecentByUser(anyLong(), any())).thenReturn(List.of());
        stubInsert();

        service.assemble(USER_ID, new CreatePaperRequest("专业课", null, 5));

        List<MockPaperQuestion> rows = capturedRows();
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < rows.size(); i++) {
            assertEquals(i + 1, rows.get(i).getSeq());
            sum = sum.add(rows.get(i).getScore());
        }
        assertEquals(0, new BigDecimal("100.00").compareTo(sum));
    }

    @Test
    @DisplayName("题量不是 5 的倍数时分值也能加总到满分")
    void scoreSumMatchesTotalScoreWhenNotDivisible() {
        when(questionMapper.selectPublishedBySubject("专业课")).thenReturn(questions(6));
        when(questionKpMapper.selectQuestionIdsByKp(7L)).thenReturn(List.of());
        when(attemptMapper.selectRecentByUser(anyLong(), any())).thenReturn(List.of());
        stubInsert();

        service.assemble(USER_ID, new CreatePaperRequest("专业课", null, 6));

        BigDecimal sum = capturedRows().stream()
                .map(MockPaperQuestion::getScore)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("100.00").compareTo(sum));
    }

    @Test
    @DisplayName("近 7 天做过的题在候选不足两倍题量时不参与降权")
    void skipPenaltyWhenCandidatesTight() {
        when(questionMapper.selectPublishedBySubject("专业课")).thenReturn(questions(5));
        when(questionKpMapper.selectQuestionIdsByKp(7L)).thenReturn(List.of());
        stubInsert();

        service.assemble(USER_ID, new CreatePaperRequest("专业课", null, 5));

        verify(attemptMapper, never()).selectRecentByUser(anyLong(), any());
    }

    private void stubInsert() {
        when(paperMapper.countByUser(USER_ID)).thenReturn(0L);
        doAnswer(invocation -> {
            MockPaper paper = invocation.getArgument(0);
            paper.setId(99L);
            return 1;
        }).when(paperMapper).insert(any(MockPaper.class));
        when(paperQuestionMapper.insertBatch(anyList())).thenReturn(5);
        when(queryService.detail(USER_ID, 99L)).thenReturn(emptyDetail());
    }

    @SuppressWarnings("unchecked")
    private List<MockPaperQuestion> capturedRows() {
        ArgumentCaptor<List<MockPaperQuestion>> captor = ArgumentCaptor.forClass(List.class);
        verify(paperQuestionMapper).insertBatch(captor.capture());
        return captor.getValue();
    }

    private List<Question> questions(int count) {
        List<Question> list = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            Question question = new Question();
            question.setId((long) i);
            question.setQuestionCode("Q_DS_TEST_" + i);
            question.setSubject("专业课");
            question.setType("SINGLE_CHOICE");
            question.setDifficulty("EASY");
            question.setStem("第 " + i + " 题的题干");
            question.setAnswer("A");
            question.setReviewStatus("APPROVED");
            question.setPublishStatus("PUBLISHED");
            list.add(question);
        }
        return list;
    }

    private PaperDetailVO emptyDetail() {
        return new PaperDetailVO(99L, "专业课模拟卷（1）", "专业课", 5,
                new BigDecimal("100.00"), "ANSWERING", null, null, null, null, List.of(), null);
    }
}