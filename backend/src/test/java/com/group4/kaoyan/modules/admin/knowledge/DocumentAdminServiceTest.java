package com.group4.kaoyan.modules.admin.knowledge;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.admin.knowledge.service.DocumentAdminService;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentChunk;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.ChunkMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KbMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.service.KnowledgeService;
import com.group4.kaoyan.modules.search.sync.SearchIndexSyncProducer;
import com.group4.kaoyan.platform.ai.embedding.EmbeddingClient;
import com.group4.kaoyan.platform.ai.vectorstore.VectorStore;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 文档管理单元测试：发布门禁、撤回幂等、元数据变更触发重建、切片编辑重建向量、删除清理。
 */
@DisplayName("文档管理")
class DocumentAdminServiceTest {

    private DocumentMapper documentMapper;
    private ChunkMapper chunkMapper;
    private KbMapper kbMapper;
    private DocumentKnowledgePointMapper docKpMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private KnowledgeService knowledgeService;
    private VectorStore vectorStore;
    private EmbeddingClient embeddingClient;
    private AiProperties props;
    private DocumentAdminService service;

    @BeforeEach
    void setUp() {
        MybatisPlusLambdaSupport.init(KbDocument.class, KbDocumentChunk.class,
                KbDocumentKnowledgePoint.class, KbKnowledgeBase.class, KnowledgePoint.class);
        documentMapper = mock(DocumentMapper.class);
        chunkMapper = mock(ChunkMapper.class);
        kbMapper = mock(KbMapper.class);
        docKpMapper = mock(DocumentKnowledgePointMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        knowledgeService = mock(KnowledgeService.class);
        vectorStore = mock(VectorStore.class);
        embeddingClient = mock(EmbeddingClient.class);
        props = new AiProperties();
        service = new DocumentAdminService(documentMapper, chunkMapper, kbMapper, docKpMapper,
                knowledgePointMapper, knowledgeService, vectorStore, embeddingClient, props,
                mock(SearchIndexSyncProducer.class));
    }

    private KbDocument doc(String status, String publishStatus, String subject) {
        KbDocument d = new KbDocument();
        d.setId(1L);
        d.setKbId(1L);
        d.setUserId(100L);
        d.setOriginalFilename("高数中值定理.md");
        d.setFileExt("md");
        d.setStatus(status);
        d.setPublishStatus(publishStatus);
        d.setActiveContentVersion("PUBLISHED".equals(publishStatus) ? 1 : 0);
        d.setProcessingContentVersion(1);
        d.setSubject(subject);
        d.setChunkCount(3);
        return d;
    }

    private KbKnowledgeBase kb(String publishStatus) {
        KbKnowledgeBase kb = new KbKnowledgeBase();
        kb.setId(1L);
        kb.setPublishStatus(publishStatus);
        return kb;
    }

    private KbDocumentKnowledgePoint relation(Long kpId) {
        KbDocumentKnowledgePoint rel = new KbDocumentKnowledgePoint();
        rel.setDocumentId(1L);
        rel.setKnowledgePointId(kpId);
        rel.setRelationType("PRIMARY");
        rel.setWeight(BigDecimal.ONE);
        return rel;
    }

    @Test
    @DisplayName("未处理完成的文档不能发布")
    void publishRequiresReady() {
        when(documentMapper.selectById(1L)).thenReturn(doc("UPLOADED", "DRAFT", "数学一"));
        BizException e = assertThrows(BizException.class, () -> service.publish(1L));
        assertTrue(e.getMessage().contains("尚未处理完成"));
    }

    @Test
    @DisplayName("未绑定 PRIMARY 知识点的文档不能发布")
    void publishRequiresPrimaryKnowledgePoint() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "DRAFT", "数学一"));
        when(kbMapper.selectById(1L)).thenReturn(kb("PUBLISHED"));
        when(docKpMapper.selectList(any())).thenReturn(List.of());
        BizException e = assertThrows(BizException.class, () -> service.publish(1L));
        assertTrue(e.getMessage().contains("未绑定 PRIMARY 知识点"));
    }

    @Test
    @DisplayName("所属知识库未发布时文档不能发布")
    void publishRequiresPublishedKb() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "DRAFT", "数学一"));
        when(kbMapper.selectById(1L)).thenReturn(kb("DRAFT"));
        BizException e = assertThrows(BizException.class, () -> service.publish(1L));
        assertTrue(e.getMessage().contains("知识库未发布"));
    }

    @Test
    @DisplayName("READY + 已绑定知识点 + 知识库已发布，可以发布")
    void publishSuccess() {
        KbDocument draft = doc("READY", "DRAFT", "数学一");
        draft.setRetrievalTestVersion(1);
        KbDocument published = doc("READY", "PUBLISHED", "数学一");
        when(documentMapper.selectById(1L)).thenReturn(draft, published);
        when(kbMapper.selectById(1L)).thenReturn(kb("PUBLISHED"));
        when(docKpMapper.selectList(any())).thenReturn(List.of(relation(7L)));
        when(chunkMapper.selectCount(any())).thenReturn(3L);
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(7L);
        kp.setCode("KP_MATH1_CALC_007");
        kp.setName("拉格朗日中值定理");
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of(kp));

        DocumentAdminService.DocVO vo = service.publish(1L);

        assertEquals("PUBLISHED", vo.publishStatus());
        assertEquals(1, vo.knowledgePoints().size());
        verify(documentMapper).update(any(), any());
    }

    @Test
    @DisplayName("未通过检索测试的文档不能发布")
    void publishRequiresRetrievalTest() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "DRAFT", "数学一"));
        when(kbMapper.selectById(1L)).thenReturn(kb("PUBLISHED"));
        when(docKpMapper.selectList(any())).thenReturn(List.of(relation(7L)));
        when(chunkMapper.selectCount(any())).thenReturn(3L);

        BizException error = assertThrows(BizException.class, () -> service.publish(1L));
        assertTrue(error.getMessage().contains("尚未通过检索测试"));
    }

    @Test
    @DisplayName("检索测试通过后发布切到最新版本，并清理旧切片与旧向量")
    void publishSwitchesToTestedVersion() {
        KbDocument staged = doc("READY", "PUBLISHED", "数学一");
        staged.setActiveContentVersion(1);
        staged.setProcessingContentVersion(2);
        staged.setRetrievalTestVersion(2);
        KbDocument switched = doc("READY", "PUBLISHED", "数学一");
        switched.setActiveContentVersion(2);
        switched.setProcessingContentVersion(2);
        switched.setRetrievalTestVersion(2);
        when(documentMapper.selectById(1L)).thenReturn(staged, switched);
        when(kbMapper.selectById(1L)).thenReturn(kb("PUBLISHED"));
        when(docKpMapper.selectList(any())).thenReturn(List.of(relation(7L)));
        when(chunkMapper.selectCount(any())).thenReturn(2L);
        KbDocumentChunk obsolete = new KbDocumentChunk();
        obsolete.setId(1001L);
        when(chunkMapper.selectList(any())).thenReturn(List.of(obsolete));

        DocumentAdminService.DocVO result = service.publish(1L);

        assertEquals("PUBLISHED", result.publishStatus());
        verify(vectorStore).deleteByChunkIds(List.of(1001L));
        verify(chunkMapper).deleteByIds(List.of(1001L));
    }

    @Test
    @DisplayName("已归档文档再次撤回幂等，不重复写库")
    void unpublishIdempotent() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "ARCHIVED", "数学一"));
        DocumentAdminService.DocVO vo = service.unpublish(1L);
        assertEquals("ARCHIVED", vo.publishStatus());
        verify(documentMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("科目变更且文档 READY，自动触发重跑流水线同步 Milvus 元数据")
    void subjectChangeTriggersReparse() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "PUBLISHED", null), doc("READY", "PUBLISHED", "数学一"));
        service.updateMeta(1L, new DocumentAdminService.UpdateReq("数学一", null, null, null, null, null));
        verify(knowledgeService).reparse(1L);
    }

    @Test
    @DisplayName("非法文档类型被拒绝")
    void invalidDocTypeRejected() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "DRAFT", "数学一"));
        BizException e = assertThrows(BizException.class, () ->
                service.updateMeta(1L, new DocumentAdminService.UpdateReq(null, "PPT", null, null, null, null)));
        assertTrue(e.getMessage().contains("文档类型非法"));
    }

    @Test
    @DisplayName("删除文档交给 KnowledgeService 统一清理 MinIO/切片/Milvus")
    void deleteDelegates() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "DRAFT", "数学一"));
        service.delete(1L);
        verify(knowledgeService).deleteDocument(1L);
    }

    @Test
    @DisplayName("切片内容修改后必须重建该条向量")
    void chunkUpdateReembeds() {
        KbDocument d = doc("READY", "PUBLISHED", "数学一");
        KbDocumentChunk old = new KbDocumentChunk();
        old.setId(1001L);
        old.setDocId(1L);
        old.setKbId(1L);
        old.setUserId(100L);
        old.setChunkIndex(1);
        old.setContent("旧内容");
        KbDocumentChunk updated = new KbDocumentChunk();
        updated.setId(1001L);
        updated.setDocId(1L);
        updated.setKbId(1L);
        updated.setUserId(100L);
        updated.setChunkIndex(1);
        updated.setContent("新内容：拉格朗日中值定理");
        updated.setPageNo(12);
        updated.setContentType("DEFINITION");

        when(documentMapper.selectById(1L)).thenReturn(d);
        when(chunkMapper.selectById(1001L)).thenReturn(old, updated);
        when(embeddingClient.embedOne(anyString())).thenReturn(new float[props.getEmbedding().getDimension()]);

        DocumentAdminService.ChunkVO vo = service.updateChunk(1L, 1001L,
                new DocumentAdminService.ChunkUpdateReq("新内容：拉格朗日中值定理", null, 12,
                        "微分中值定理", "拉格朗日中值定理", "DEFINITION"));

        assertEquals("新内容：拉格朗日中值定理", vo.content());
        verify(vectorStore).upsert(any());
    }

    @Test
    @DisplayName("切片不属于该文档时返回 404")
    void chunkMustBelongToDocument() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "DRAFT", "数学一"));
        KbDocumentChunk other = new KbDocumentChunk();
        other.setId(2002L);
        other.setDocId(9L);
        when(chunkMapper.selectById(2002L)).thenReturn(other);

        BizException e = assertThrows(BizException.class, () -> service.updateChunk(1L, 2002L,
                new DocumentAdminService.ChunkUpdateReq("x", null, null, null, null, null)));
        assertEquals(404, e.getCode());
    }

    @Test
    @DisplayName("READY 文档绑定知识点后重新生成新版本，不直接篡改当前版本")
    void bindKnowledgePointsSchedulesReparse() {
        when(documentMapper.selectById(1L)).thenReturn(doc("READY", "DRAFT", "数学一"));
        when(docKpMapper.selectList(any())).thenReturn(List.of(relation(7L)));
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(7L);
        kp.setName("拉格朗日中值定理");
        kp.setSubject("数学一");
        when(knowledgePointMapper.selectById(7L)).thenReturn(kp);
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of(kp));

        service.bindKnowledgePoints(1L, new DocumentAdminService.BindReq(List.of(7L), null));

        verify(knowledgeService).reparse(1L);
        verify(chunkMapper, never()).update(any(), any());
    }
}
