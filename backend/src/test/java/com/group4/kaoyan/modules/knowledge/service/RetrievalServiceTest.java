package com.group4.kaoyan.modules.knowledge.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentChunk;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.mapper.ChunkMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KbMapper;
import com.group4.kaoyan.platform.ai.embedding.EmbeddingClient;
import com.group4.kaoyan.platform.ai.vectorstore.VectorStore;
import com.group4.kaoyan.testsupport.MybatisPlusLambdaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 检索服务单元测试：只检索 PUBLISHED 文档、科目/知识点过滤、阈值与 TopK、不回退全库。
 */
@DisplayName("知识库检索")
class RetrievalServiceTest {

    private EmbeddingClient embeddingClient;
    private VectorStore vectorStore;
    private KbMapper kbMapper;
    private DocumentMapper documentMapper;
    private ChunkMapper chunkMapper;
    private AiProperties props;
    private SubjectRecognitionService subjectRecognitionService;
    private RetrievalService service;

    @BeforeEach
    void setUp() {
        MybatisPlusLambdaSupport.init(KbKnowledgeBase.class, KbDocument.class, KbDocumentChunk.class);
        embeddingClient = mock(EmbeddingClient.class);
        vectorStore = mock(VectorStore.class);
        kbMapper = mock(KbMapper.class);
        documentMapper = mock(DocumentMapper.class);
        chunkMapper = mock(ChunkMapper.class);
        subjectRecognitionService = mock(SubjectRecognitionService.class);
        props = new AiProperties();
        props.getMilvus().setTopK(6);
        props.getMilvus().setScoreThreshold(0.3);
        service = new RetrievalService(embeddingClient, vectorStore, kbMapper, documentMapper, chunkMapper,
                props, subjectRecognitionService);
    }

    private KbKnowledgeBase kb(Long id, int visibility) {
        KbKnowledgeBase kb = new KbKnowledgeBase();
        kb.setId(id);
        kb.setVisibility(visibility);
        kb.setStatus(1);
        kb.setName("考研数学一");
        kb.setPublishStatus("PUBLISHED");
        return kb;
    }

    private KbDocument doc(Long id, Long kbId) {
        KbDocument d = new KbDocument();
        d.setId(id);
        d.setKbId(kbId);
        d.setStatus("READY");
        d.setPublishStatus("PUBLISHED");
        d.setActiveContentVersion(1);
        d.setProcessingContentVersion(2);
        return d;
    }

    private KbDocumentChunk chunk(Long id, Long docId, int version) {
        KbDocumentChunk chunk = new KbDocumentChunk();
        chunk.setId(id);
        chunk.setDocId(docId);
        chunk.setContentVersion(version);
        return chunk;
    }

    @Test
    @DisplayName("学生端只按公开库过滤，且只取已发布文档")
    void studentScopeUsesPublicKbAndPublishedDocs() {
        when(kbMapper.selectList(any())).thenReturn(List.of(kb(1L, 1)));
        when(documentMapper.selectList(any())).thenReturn(List.of(doc(10L, 1L), doc(11L, 1L)));
        when(chunkMapper.selectList(any())).thenReturn(List.of(
                chunk(1001L, 10L, 1), chunk(2001L, 10L, 2),
                chunk(1002L, 11L, 1), chunk(2002L, 11L, 2)));

        String expr = service.buildExpr(new RetrievalService.Query(null, null, null, false, 0, null));

        assertEquals("kb_id in [1] && doc_id in [10, 11] && chunk_id in [1001, 1002]", expr);
    }

    @Test
    @DisplayName("科目与知识点过滤拼进 Milvus 表达式")
    void subjectAndKnowledgePointFilters() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 1));
        when(documentMapper.selectList(any())).thenReturn(List.of(doc(10L, 1L)));
        when(chunkMapper.selectList(any())).thenReturn(List.of(
                chunk(1001L, 10L, 1), chunk(2001L, 10L, 2)));

        String expr = service.buildExpr(new RetrievalService.Query(
                1L, "数学一", List.of(7L, 9L), true, 5, null, true));

        assertEquals("subject == \"数学一\" && kb_id in [1] && doc_id in [10] && chunk_id in [2001] "
                + "&& knowledge_point_id in [7, 9]", expr);
    }

    @Test
    @DisplayName("没有已发布文档时直接返回 null，不回退成全库检索")
    void noPublishedDocMeansNoSearch() {
        when(kbMapper.selectList(any())).thenReturn(List.of(kb(1L, 1)));
        when(documentMapper.selectList(any())).thenReturn(List.of());

        RetrievalService.Query q = new RetrievalService.Query(null, "数学一", null, false, 0, null);
        assertNull(service.buildExpr(q));
        assertTrue(service.retrieve(q, "中值定理").isEmpty());
        verify(vectorStore, never()).search(any(), anyString(), anyInt());
    }

    @Test
    @DisplayName("学生没有任何公开库时不检索")
    void noPublicKbMeansNoSearch() {
        when(kbMapper.selectList(any())).thenReturn(List.of(kb(2L, 0)));
        assertNull(service.buildExpr(new RetrievalService.Query(null, null, null, false, 0, null)));
    }

    @Test
    @DisplayName("知识点 ID 全部非法时不放宽条件")
    void invalidKnowledgePointIdsMeanNoSearch() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 1));
        assertNull(service.buildExpr(new RetrievalService.Query(
                1L, null, List.of(0L, -1L), true, 0, null)));
    }

    @Test
    @DisplayName("管理员指定不存在的知识库返回 404")
    void adminUnknownKbThrows404() {
        when(kbMapper.selectById(99L)).thenReturn(null);
        BizException e = assertThrows(BizException.class, () ->
                service.buildExpr(new RetrievalService.Query(99L, null, null, true, 0, null)));
        assertEquals(404, e.getCode());
    }

    @Test
    @DisplayName("TopK 与阈值生效，命中结果带知识点和页码")
    void topKThresholdAndMetadata() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 1));
        when(documentMapper.selectList(any())).thenReturn(List.of(doc(10L, 1L)));
        when(chunkMapper.selectList(any())).thenReturn(List.of(
                chunk(1001L, 10L, 1), chunk(2001L, 10L, 2)));
        when(embeddingClient.embedOne("中值定理怎么用")).thenReturn(new float[]{0.1f, 0.2f});
        when(vectorStore.search(any(), anyString(), anyInt())).thenReturn(List.of(
                new VectorStore.Hit(1001L, 10L, 1L, "拉格朗日中值定理内容", "高数.md",
                        0.92f, "数学一", 7L, 12, "微分中值定理", "DEFINITION"),
                new VectorStore.Hit(1002L, 10L, 1L, "无关内容", "高数.md",
                        0.11f, "数学一", 7L, 13, "微分中值定理", "OTHER")));

        List<RetrievalService.Retrieved> hits = service.retrieve(
                new RetrievalService.Query(1L, "数学一", List.of(7L), true, 5, 0.3), "中值定理怎么用");

        assertEquals(1, hits.size());
        assertEquals(1001L, hits.get(0).chunkId());
        assertEquals(7L, hits.get(0).knowledgePointId());
        assertEquals(12, hits.get(0).pageNo());
        assertEquals("DEFINITION", hits.get(0).contentType());
        verify(vectorStore).search(any(), anyString(), org.mockito.ArgumentMatchers.eq(5));
    }

    @Test
    @DisplayName("管理端检索测试包含未发布草稿，学生链路仍排除")
    void adminRetrievalTestIncludesUnpublishedDocs() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 1));
        when(documentMapper.selectList(any())).thenReturn(List.of(doc(10L, 1L)));
        when(chunkMapper.selectList(any())).thenReturn(List.of(
                chunk(1001L, 10L, 1), chunk(2001L, 10L, 2)));

        service.buildExpr(new RetrievalService.Query(1L, null, null, true, 5, null, true));
        String adminSql = capturedDocSql();

        service.buildExpr(new RetrievalService.Query(1L, null, null, true, 5, null, false));
        String studentSql = capturedDocSql();

        assertTrue(adminSql.toUpperCase().contains(" OR "),
                "管理端应包含 READY 草稿或旧发布版本：" + adminSql);
        assertTrue(studentSql.contains("publish_status"), "学生链路必须限制发布状态：" + studentSql);
    }

    private String capturedDocSql() {
        org.mockito.ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.Wrapper> captor =
                org.mockito.ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.Wrapper.class);
        verify(documentMapper, atLeastOnce()).selectList(captor.capture());
        return String.valueOf(captor.getValue().getSqlSegment());
    }

    @Test
    @DisplayName("空问题直接拒绝")
    void blankQueryRejected() {
        assertThrows(BizException.class, () -> service.retrieve(
                new RetrievalService.Query(1L, null, null, true, 0, null), "  "));
    }

    @Test
    @DisplayName("学生答疑链路先做科目识别，识别结果进入 Milvus 过滤")
    void recognizedSubjectIsApplied() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 1));
        when(documentMapper.selectList(any())).thenReturn(List.of(doc(10L, 1L)));
        when(chunkMapper.selectList(any())).thenReturn(List.of(chunk(1001L, 10L, 1)));
        when(subjectRecognitionService.recognize("中值定理怎么用")).thenReturn("数学一");
        when(embeddingClient.embedOne("中值定理怎么用")).thenReturn(new float[]{0.1f});

        service.retrieve(1L, "中值定理怎么用", true);

        org.mockito.ArgumentCaptor<String> expr =
                org.mockito.ArgumentCaptor.forClass(String.class);
        verify(vectorStore).search(any(), expr.capture(), anyInt());
        assertTrue(expr.getValue().startsWith("subject == \"数学一\""),
                "识别到科目后必须先按科目过滤：" + expr.getValue());
    }

    @Test
    @DisplayName("识别不到科目时只按知识库范围收窄，不放开成全库")
    void unrecognizedSubjectKeepsScope() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 1));
        when(documentMapper.selectList(any())).thenReturn(List.of(doc(11L, 1L)));
        when(chunkMapper.selectList(any())).thenReturn(List.of(chunk(1002L, 11L, 1)));
        when(subjectRecognitionService.recognize("考研总分多少")).thenReturn(null);
        when(embeddingClient.embedOne(anyString())).thenReturn(new float[]{0.1f});
        when(vectorStore.search(any(), anyString(), anyInt())).thenReturn(List.of());

        service.retrieve(1L, "考研总分多少", true);

        org.mockito.ArgumentCaptor<String> expr =
                org.mockito.ArgumentCaptor.forClass(String.class);
        verify(vectorStore).search(any(), expr.capture(), anyInt());
        assertEquals("kb_id in [1] && doc_id in [11] && chunk_id in [1002]", expr.getValue());
    }
}
