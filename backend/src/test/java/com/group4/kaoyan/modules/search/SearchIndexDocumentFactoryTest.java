package com.group4.kaoyan.modules.search;

import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentChunk;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.entity.QuestionKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.ChunkMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.search.service.SearchIndexDocumentFactory;
import com.group4.kaoyan.testsupport.MybatisPlusLambdaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("索引文档组装")
class SearchIndexDocumentFactoryTest {

    private DocumentMapper documentMapper;
    private ChunkMapper chunkMapper;
    private DocumentKnowledgePointMapper docKpMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private SearchIndexDocumentFactory factory;

    @BeforeEach
    void setUp() {
        MybatisPlusLambdaSupport.init(KbDocument.class, KbDocumentChunk.class,
                KbDocumentKnowledgePoint.class, KnowledgePoint.class,
                Question.class, QuestionKnowledgePoint.class);
        documentMapper = mock(DocumentMapper.class);
        chunkMapper = mock(ChunkMapper.class);
        docKpMapper = mock(DocumentKnowledgePointMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        factory = new SearchIndexDocumentFactory(documentMapper, chunkMapper, docKpMapper,
                knowledgePointMapper, questionMapper, questionKpMapper);
    }

    @Test
    @DisplayName("资料按 activeContentVersion 切片，带标题/正文/知识点/科目")
    void materialDocCarriesServingVersionOnly() {
        KbDocument doc = new KbDocument();
        doc.setId(1L);
        doc.setKbId(2L);
        doc.setPublishStatus(KnowledgeConstants.PUBLISH_PUBLISHED);
        doc.setActiveContentVersion(2);
        doc.setDocType("LECTURE");
        doc.setSubject("数学一");
        doc.setSourceName("高数讲义");
        doc.setUpdateTime(LocalDateTime.of(2026, 1, 1, 1, 1));

        KbDocumentChunk chunk = new KbDocumentChunk();
        chunk.setId(11L);
        chunk.setDocId(1L);
        chunk.setContentVersion(2);
        chunk.setChunkIndex(1);
        chunk.setContent("拉格朗日中值定理：若函数连续可导，则存在一点……");
        chunk.setPageNo(3);
        chunk.setChapter("微分中值定理");

        KbDocumentKnowledgePoint relation = new KbDocumentKnowledgePoint();
        relation.setDocumentId(1L);
        relation.setKnowledgePointId(101L);

        KnowledgePoint point = new KnowledgePoint();
        point.setId(101L);
        point.setName("拉格朗日中值定理");

        when(documentMapper.selectList(any())).thenReturn(List.of(doc));
        when(chunkMapper.selectList(any())).thenReturn(List.of(chunk));
        when(docKpMapper.selectList(any())).thenReturn(List.of(relation));
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of(point));

        var docs = factory.materialDocs(null, null);

        assertEquals(1, docs.size());
        Map<String, Object> source = docs.get(0).source();
        assertEquals("material-1-11", docs.get(0).id());
        assertEquals("高数讲义", source.get("title"));
        assertEquals("MATH1", source.get("subjectCode"));
        assertEquals("LECTURE", source.get("resultType"));
        assertEquals(3, source.get("pageNo"));
        assertEquals(List.of(101L), source.get("knowledgePointIds"));
        assertEquals(List.of("拉格朗日中值定理"), source.get("knowledgePointNames"));
        assertTrue(String.valueOf(source.get("content")).contains("拉格朗日"));
    }

    @Test
    @DisplayName("已发布题目只写题干，不写答案和解析")
    void questionDocNeverLeaksAnswer() {
        Question question = new Question();
        question.setId(7L);
        question.setQuestionCode("Q_MATH1_CALC_007_001");
        question.setStem("求函数在区间上的最大值");
        question.setAnswer("答案：1");
        question.setExplanation("解析：先求导");
        question.setSubject("数学一");
        question.setType("SINGLE_CHOICE");
        question.setDifficulty("MEDIUM");
        question.setReviewStatus(KnowledgeConstants.REVIEW_APPROVED);
        question.setPublishStatus(KnowledgeConstants.PUBLISH_PUBLISHED);

        QuestionKnowledgePoint relation = new QuestionKnowledgePoint();
        relation.setQuestionId(7L);
        relation.setKnowledgePointId(101L);
        relation.setRelationType(KnowledgeConstants.RELATION_PRIMARY);
        KnowledgePoint point = new KnowledgePoint();
        point.setId(101L);
        point.setName("函数最值");

        when(questionKpMapper.selectList(any())).thenReturn(List.of(relation));
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of(point));

        var doc = factory.questionDoc(question);

        assertNotNull(doc);
        assertEquals("question-7", doc.id());
        assertEquals(7L, doc.source().get("questionId"));
        assertEquals("求函数在区间上的最大值", doc.source().get("stem"));
        assertFalse(doc.source().containsKey("answer"));
        assertFalse(doc.source().containsKey("explanation"));
        assertFalse(doc.source().toString().contains("答案：1"));
        assertFalse(doc.source().toString().contains("解析：先求导"));
        assertEquals(2, doc.source().get("difficultyRank"));
    }

    @Test
    @DisplayName("408 子科目与专业课统一映射为 CS408，未知科目保留原值")
    void subjectCodeNormalizes408Aliases() {
        QuestionKnowledgePoint relation = new QuestionKnowledgePoint();
        relation.setQuestionId(9L);
        relation.setKnowledgePointId(101L);
        relation.setRelationType(KnowledgeConstants.RELATION_PRIMARY);
        KnowledgePoint point = new KnowledgePoint();
        point.setId(101L);
        point.setName("栈");
        when(questionKpMapper.selectList(any())).thenReturn(List.of(relation));
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of(point));

        for (String subject : List.of("计算机 408", "408", "计算机组成原理", "计算机操作系统",
                "计算机网络", "数据结构", "专业课")) {
            Question question = new Question();
            question.setId(9L);
            question.setStem("题干");
            question.setSubject(subject);
            question.setReviewStatus(KnowledgeConstants.REVIEW_APPROVED);
            question.setPublishStatus(KnowledgeConstants.PUBLISH_PUBLISHED);

            var doc = factory.questionDoc(question);

            assertNotNull(doc);
            assertEquals("CS408", doc.source().get("subjectCode"), subject);
            assertEquals("计算机 408", doc.source().get("subjectName"), subject);
        }

        Question unknown = new Question();
        unknown.setId(10L);
        unknown.setStem("题干");
        unknown.setSubject("英语");
        unknown.setReviewStatus(KnowledgeConstants.REVIEW_APPROVED);
        unknown.setPublishStatus(KnowledgeConstants.PUBLISH_PUBLISHED);
        var doc = factory.questionDoc(unknown);
        assertNotNull(doc);
        assertEquals("英语", doc.source().get("subjectCode"));
        assertEquals("英语", doc.source().get("subjectName"));
    }

    @Test
    @DisplayName("未审核/未发布/无 PRIMARY 知识点的题目不进索引")
    void ineligibleQuestionReturnsNull() {
        Question question = new Question();
        question.setId(8L);
        question.setReviewStatus(KnowledgeConstants.REVIEW_DRAFT);
        question.setPublishStatus(KnowledgeConstants.PUBLISH_PUBLISHED);
        assertNull(factory.questionDoc(question));

        question.setReviewStatus(KnowledgeConstants.REVIEW_APPROVED);
        question.setPublishStatus(KnowledgeConstants.PUBLISH_DRAFT);
        assertNull(factory.questionDoc(question));

        question.setPublishStatus(KnowledgeConstants.PUBLISH_PUBLISHED);
        when(questionKpMapper.selectList(any())).thenReturn(List.of());
        assertNull(factory.questionDoc(question));
    }
}
