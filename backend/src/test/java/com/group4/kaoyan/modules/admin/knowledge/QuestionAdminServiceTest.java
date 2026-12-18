package com.group4.kaoyan.modules.admin.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.admin.knowledge.service.QuestionAdminService;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.entity.QuestionKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.search.sync.SearchIndexSyncProducer;
import com.group4.kaoyan.testsupport.MybatisPlusLambdaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 题库单元测试：发布门禁、推荐候选过滤、导入幂等、选择题必须带选项。
 */
@DisplayName("题库管理")
class QuestionAdminServiceTest {

    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private QuestionAdminService service;

    @BeforeEach
    void setUp() {
        MybatisPlusLambdaSupport.init(Question.class, QuestionKnowledgePoint.class, KnowledgePoint.class);
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        service = new QuestionAdminService(questionMapper, questionKpMapper,
                knowledgePointMapper, new ObjectMapper(), mock(SearchIndexSyncProducer.class),
                mock(com.group4.kaoyan.modules.questionbank.service.QuestionBankMatchService.class));
    }

    private Question question(Long id, String review, String publish) {
        Question q = new Question();
        q.setId(id);
        q.setQuestionCode("Q_MATH1_CALC_007_001");
        q.setSubject("数学一");
        q.setType("SINGLE_CHOICE");
        q.setDifficulty("EASY");
        q.setStem("题干");
        q.setOptionsJson("{\"A\":\"1\"}");
        q.setAnswer("A");
        q.setExplanation("解析");
        q.setReviewStatus(review);
        q.setPublishStatus(publish);
        q.setVersion(0);
        return q;
    }

    private QuestionKnowledgePoint link(Long questionId, Long kpId, String type) {
        QuestionKnowledgePoint l = new QuestionKnowledgePoint();
        l.setQuestionId(questionId);
        l.setKnowledgePointId(kpId);
        l.setRelationType(type);
        l.setWeight(BigDecimal.ONE);
        return l;
    }

    @Test
    @DisplayName("未审核通过的题目不能发布")
    void publishRequiresApproved() {
        when(questionMapper.selectById(1L)).thenReturn(question(1L, "DRAFT", "DRAFT"));
        BizException e = assertThrows(BizException.class, () -> service.publish(1L));
        assertTrue(e.getMessage().contains("未审核通过"));
    }

    @Test
    @DisplayName("没有 PRIMARY 知识点的题目不能发布")
    void publishRequiresPrimary() {
        when(questionMapper.selectById(1L)).thenReturn(question(1L, "APPROVED", "DRAFT"));
        when(questionKpMapper.selectCount(any())).thenReturn(0L);
        BizException e = assertThrows(BizException.class, () -> service.publish(1L));
        assertTrue(e.getMessage().contains("PRIMARY 知识点"));
    }

    @Test
    @DisplayName("APPROVED + 有 PRIMARY 可以发布")
    void publishSuccess() {
        when(questionMapper.selectById(1L)).thenReturn(question(1L, "APPROVED", "DRAFT"),
                question(1L, "APPROVED", "PUBLISHED"));
        when(questionKpMapper.selectCount(any())).thenReturn(1L);
        when(questionKpMapper.selectList(any())).thenReturn(List.of(link(1L, 7L, "PRIMARY")));

        QuestionAdminService.QuestionVO vo = service.publish(1L);

        assertEquals("PUBLISHED", vo.publishStatus());
        assertEquals(1, vo.knowledgePoints().size());
    }

    @Test
    @DisplayName("推荐候选只认 APPROVED + PUBLISHED + PRIMARY")
    void recommendableFilters() {
        Question q1 = question(1L, "APPROVED", "PUBLISHED");
        Question q2 = question(2L, "APPROVED", "PUBLISHED");
        when(questionMapper.selectList(any())).thenReturn(List.of(q1, q2));
        when(questionKpMapper.selectList(any())).thenReturn(List.of(link(1L, 7L, "PRIMARY")));

        List<Question> result = service.recommendable("数学一", List.of(7L), 10);

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getId());
    }

    @Test
    @DisplayName("选择题没有选项直接拒绝")
    void choiceRequiresOptions() {
        BizException e = assertThrows(BizException.class, () -> service.create(
                new QuestionAdminService.SaveReq("Q_MATH1_CALC_007_001", "数学一", "SINGLE_CHOICE",
                        "EASY", "题干", null, "A", "解析", null, List.of(7L), null)));
        assertTrue(e.getMessage().contains("options"));
    }

    @Test
    @DisplayName("非法题目类型拒绝")
    void invalidTypeRejected() {
        BizException e = assertThrows(BizException.class, () -> service.create(
                new QuestionAdminService.SaveReq("Q_MATH1_CALC_007_002", "数学一", "ESSAY",
                        "EASY", "题干", null, "A", "解析", null, List.of(7L), null)));
        assertTrue(e.getMessage().contains("题目类型非法"));
    }

    @Test
    @DisplayName("重复题号返回 409")
    void duplicateQuestionCode() {
        when(questionMapper.selectOne(any())).thenReturn(question(1L, "DRAFT", "DRAFT"));
        BizException e = assertThrows(BizException.class, () -> service.create(
                new QuestionAdminService.SaveReq("Q_MATH1_CALC_007_001", "数学一", "TRUE_FALSE",
                        "EASY", "题干", null, "T", "解析", null, List.of(7L), null)));
        assertEquals(409, e.getCode());
    }

    @Test
    @DisplayName("导入相同内容第二次全部 skipped")
    void importIdempotent() {
        Question exist = question(1L, "APPROVED", "PUBLISHED");
        exist.setSourceName(null);
        when(questionMapper.selectOne(any())).thenReturn(exist);
        when(questionKpMapper.selectList(any())).thenReturn(List.of(link(1L, 7L, "PRIMARY")));

        String body = "[{\"questionCode\":\"Q_MATH1_CALC_007_001\",\"subject\":\"数学一\","
                + "\"type\":\"SINGLE_CHOICE\",\"difficulty\":\"EASY\",\"stem\":\"题干\","
                + "\"options\":{\"A\":\"1\"},\"answer\":\"A\",\"explanation\":\"解析\","
                + "\"knowledgePointIds\":[7]}]";

        QuestionAdminService.ImportResult result = service.importItems(body);
        assertEquals(0, result.created());
        assertEquals(0, result.updated());
        assertEquals(1, result.skipped());
        assertTrue(result.errors().isEmpty());
        verify(questionMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("批量审核去重、跳过已通过题目并逐题通过待审核题目")
    void batchApproveProcessesOnlyPendingQuestions() {
        when(questionMapper.selectById(1L)).thenReturn(question(1L, "PENDING_REVIEW", "DRAFT"));
        when(questionMapper.selectById(2L)).thenReturn(question(2L, "APPROVED", "DRAFT"));

        QuestionAdminService.BatchResult result = service.batchApprove(List.of(1L, 2L, 1L));

        assertEquals(2, result.requested());
        assertEquals(1, result.processed());
        assertEquals(1, result.skipped());
        assertTrue(result.errors().isEmpty());
        verify(questionMapper).update(any(), any());
    }

    @Test
    @DisplayName("批量发布逐题校验：合法题发布，未审核/缺主知识点报错，已发布跳过")
    void batchPublishValidatesEachQuestion() {
        when(questionMapper.selectById(1L)).thenReturn(question(1L, "APPROVED", "DRAFT"));
        when(questionMapper.selectById(2L)).thenReturn(question(2L, "PENDING_REVIEW", "DRAFT"));
        when(questionMapper.selectById(3L)).thenReturn(question(3L, "APPROVED", "DRAFT"));
        when(questionMapper.selectById(4L)).thenReturn(question(4L, "APPROVED", "PUBLISHED"));
        when(questionKpMapper.selectCount(any())).thenReturn(1L, 0L);

        QuestionAdminService.BatchResult result =
                service.batchPublish(List.of(1L, 2L, 3L, 4L));

        assertEquals(4, result.requested());
        assertEquals(1, result.processed());
        assertEquals(1, result.skipped());
        assertEquals(2, result.errors().size());
        assertTrue(result.errors().get(0).contains("未审核通过"));
        assertTrue(result.errors().get(1).contains("PRIMARY 知识点"));
    }
}
