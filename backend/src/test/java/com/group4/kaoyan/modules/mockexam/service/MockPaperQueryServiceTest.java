package com.group4.kaoyan.modules.mockexam.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.mockexam.dto.MockReportVO;
import com.group4.kaoyan.modules.mockexam.dto.PaperDetailVO;
import com.group4.kaoyan.modules.mockexam.dto.PaperListItemVO;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperMapper;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperQuestionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("模考试卷查询")
class MockPaperQueryServiceTest {

    private static final Long USER_ID = 10001L;
    private static final Long OTHER_USER = 20002L;
    private static final Long PAPER_ID = 500L;
    private static final Long KP_ID = 7L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 10, 0);

    private MockPaperMapper paperMapper;
    private MockPaperQuestionMapper paperQuestionMapper;
    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private MockPaperQueryService service;

    @BeforeEach
    void setUp() {
        paperMapper = mock(MockPaperMapper.class);
        paperQuestionMapper = mock(MockPaperQuestionMapper.class);
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        service = new MockPaperQueryService(paperMapper, paperQuestionMapper, questionMapper,
                questionKpMapper, knowledgePointMapper, new ObjectMapper());
    }

    @Test
    @DisplayName("未交卷的试卷不下发答案、解析与报告")
    void hideAnswerBeforeSubmit() {
        when(paperMapper.selectById(PAPER_ID)).thenReturn(paper("ANSWERING", null, null));
        when(paperQuestionMapper.selectByPaperId(PAPER_ID)).thenReturn(rows());
        stubQuestions();

        PaperDetailVO detail = service.detail(USER_ID, PAPER_ID);

        assertEquals(5, detail.questions().size());
        for (PaperDetailVO.PaperQuestionVO question : detail.questions()) {
            assertNull(question.answer(), "未交卷不能下发答案");
            assertNull(question.explanation(), "未交卷不能下发解析");
            assertNull(question.knowledgePoints(), "未交卷不能下发知识点");
        }
        assertNull(detail.report());
        assertEquals("A", detail.questions().get(0).userAnswer());
    }

    @Test
    @DisplayName("已交卷的试卷返回答案、解析与按知识点聚合的报告")
    void returnReportAfterScored() {
        when(paperMapper.selectById(PAPER_ID))
                .thenReturn(paper("SCORED", new BigDecimal("80.00"), 4));
        when(paperQuestionMapper.selectByPaperId(PAPER_ID)).thenReturn(rows());
        stubQuestions();
        when(questionKpMapper.selectPrimaryKpIds(anyLong())).thenReturn(List.of(KP_ID));
        when(knowledgePointMapper.selectById(KP_ID)).thenReturn(knowledgePoint());

        PaperDetailVO detail = service.detail(USER_ID, PAPER_ID);

        assertEquals("A", detail.questions().get(0).answer());
        assertNotNull(detail.questions().get(0).explanation());
        assertNotNull(detail.report());

        MockReportVO report = detail.report();
        assertEquals(0, new BigDecimal("80.00").compareTo(report.score()));
        assertEquals(4, report.correctCount());
        assertEquals(1, report.weakKnowledgePoints().size());

        MockReportVO.WeakPointVO weak = report.weakKnowledgePoints().get(0);
        assertEquals(KP_ID, weak.knowledgePointId());
        assertEquals("线性表", weak.name());
        assertEquals(1, weak.wrongCount());
        assertEquals(5, weak.totalCount());
        assertEquals("KNOWLEDGE_POINT", weak.deepLink().type());
        assertEquals(KP_ID, weak.deepLink().id());
        assertEquals("/learn/qa?kp=" + KP_ID, weak.deepLink().path());
    }

    @Test
    @DisplayName("他人试卷返回无权访问")
    void rejectOtherUsersPaper() {
        when(paperMapper.selectById(PAPER_ID)).thenReturn(paper("ANSWERING", null, null));

        BizException ex = assertThrows(BizException.class, () -> service.detail(OTHER_USER, PAPER_ID));
        assertEquals(ErrorCode.NO_DATA_ACCESS, ex.getCode());
    }

    @Test
    @DisplayName("不存在的试卷返回 404")
    void rejectMissingPaper() {
        when(paperMapper.selectById(PAPER_ID)).thenReturn(null);

        BizException ex = assertThrows(BizException.class, () -> service.detail(USER_ID, PAPER_ID));
        assertEquals(404, ex.getCode());
    }

    @Test
    @DisplayName("列表为空时返回空分页且不查明细")
    void emptyPage() {
        when(paperMapper.countByUser(USER_ID)).thenReturn(0L);

        PageResult<PaperListItemVO> page = service.page(USER_ID, 1, 20);

        assertTrue(page.items().isEmpty());
        assertEquals(0, page.total());
        verifyNoDetailQuery();
    }

    @Test
    @DisplayName("列表项字段与时间格式符合契约")
    void listItemFields() {
        when(paperMapper.countByUser(USER_ID)).thenReturn(1L);
        when(paperMapper.selectPageByUser(USER_ID, 0, 20))
                .thenReturn(List.of(paper("SCORED", new BigDecimal("80.00"), 4)));

        PageResult<PaperListItemVO> page = service.page(USER_ID, 1, 20);

        PaperListItemVO item = page.items().get(0);
        assertEquals(PAPER_ID, item.paperId());
        assertEquals("专业课模拟卷（第 1 套）", item.title());
        assertEquals("SCORED", item.status());
        assertEquals("2026-12-18T10:00:00+08:00", item.submittedAt());
        assertFalse(item.submittedAt().contains("Z"), "时间必须是 +08:00 偏移，不是 UTC");
    }

    private void verifyNoDetailQuery() {
        org.mockito.Mockito.verify(paperMapper, org.mockito.Mockito.never())
                .selectPageByUser(anyLong(), org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyInt());
    }

    private MockPaper paper(String status, BigDecimal score, Integer correctCount) {
        MockPaper paper = new MockPaper();
        paper.setId(PAPER_ID);
        paper.setUserId(USER_ID);
        paper.setTitle("专业课模拟卷（第 1 套）");
        paper.setSubject("专业课");
        paper.setQuestionCount(5);
        paper.setTotalScore(new BigDecimal("100.00"));
        paper.setStatus(status);
        paper.setScore(score);
        paper.setCorrectCount(correctCount);
        paper.setStartedAt(NOW.minusMinutes(50));
        paper.setSubmittedAt(NOW);
        paper.setCreateTime(NOW.minusMinutes(50));
        return paper;
    }

    /** 5 道题：前 4 题答对，最后 1 题答错 */
    private List<MockPaperQuestion> rows() {
        List<MockPaperQuestion> rows = new java.util.ArrayList<>();
        for (long i = 1; i <= 5; i++) {
            MockPaperQuestion row = new MockPaperQuestion();
            row.setPaperId(PAPER_ID);
            row.setQuestionId(i);
            row.setSeq((int) i);
            row.setScore(new BigDecimal("20.00"));
            row.setUserAnswer(i == 5 ? "B" : "A");
            row.setCorrect(i == 5 ? 0 : 1);
            rows.add(row);
        }
        return rows;
    }

    private void stubQuestions() {
        for (long i = 1; i <= 5; i++) {
            Question question = new Question();
            question.setId(i);
            question.setType("SINGLE_CHOICE");
            question.setStem("第 " + i + " 题");
            question.setAnswer("A");
            question.setExplanation("解析 " + i);
            question.setOptionsJson("{\"A\":\"选项A\",\"B\":\"选项B\"}");
            when(questionMapper.selectById(i)).thenReturn(question);
        }
    }

    private KnowledgePoint knowledgePoint() {
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(KP_ID);
        kp.setName("线性表");
        return kp;
    }
}