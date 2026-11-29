package com.group4.kaoyan.modules.knowledge.service;

import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentChunk;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.mapper.ChunkMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KbMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.parse.DocumentParserFactory;
import com.group4.kaoyan.modules.knowledge.parse.TextSplitter;
import com.group4.kaoyan.platform.ai.embedding.EmbeddingClient;
import com.group4.kaoyan.platform.ai.vectorstore.VectorStore;
import com.group4.kaoyan.platform.storage.StorageService;
import com.group4.kaoyan.testsupport.MybatisPlusLambdaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("文档处理版本切换")
class DocumentProcessVersioningTest {

    private DocumentMapper documentMapper;
    private ChunkMapper chunkMapper;
    private KbMapper kbMapper;
    private StorageService storageService;
    private DocumentParserFactory parserFactory;
    private TextSplitter textSplitter;
    private EmbeddingClient embeddingClient;
    private VectorStore vectorStore;
    private DocumentProcessService service;

    @BeforeEach
    void setUp() {
        MybatisPlusLambdaSupport.init(KbDocument.class, KbDocumentChunk.class,
                KbDocumentKnowledgePoint.class, KbKnowledgeBase.class);
        documentMapper = mock(DocumentMapper.class);
        chunkMapper = mock(ChunkMapper.class);
        kbMapper = mock(KbMapper.class);
        storageService = mock(StorageService.class);
        parserFactory = mock(DocumentParserFactory.class);
        textSplitter = mock(TextSplitter.class);
        embeddingClient = mock(EmbeddingClient.class);
        vectorStore = mock(VectorStore.class);
        AiProperties props = new AiProperties();
        props.getEmbedding().setDimension(4);
        props.getEmbedding().setBatchSize(16);
        service = new DocumentProcessService(
                documentMapper,
                chunkMapper,
                kbMapper,
                mock(DocumentKnowledgePointMapper.class),
                mock(KnowledgePointMapper.class),
                mock(KnowledgePointAliasMapper.class),
                storageService,
                parserFactory,
                textSplitter,
                embeddingClient,
                vectorStore,
                props,
                mock(DocumentFailureRecorder.class));
    }

    @Test
    @DisplayName("已发布文档处理新版本时保留 activeContentVersion 的旧切片，等待测试后切换")
    void publishedDocumentKeepsActiveVersionWhileStagingNewVersion() {
        KbDocument doc = new KbDocument();
        doc.setId(12L);
        doc.setKbId(1L);
        doc.setUserId(100L);
        doc.setOriginalFilename("中值定理.md");
        doc.setFileExt("md");
        doc.setObjectKey("100/1/a.md");
        doc.setSubject("数学一");
        doc.setStatus("UPLOADED");
        doc.setPublishStatus("PUBLISHED");
        doc.setActiveContentVersion(1);
        doc.setProcessingContentVersion(2);
        when(documentMapper.selectById(12L)).thenReturn(doc);

        KbKnowledgeBase kb = new KbKnowledgeBase();
        kb.setId(1L);
        kb.setSubject("数学一");
        when(kbMapper.selectById(1L)).thenReturn(kb);

        KbDocumentChunk active = new KbDocumentChunk();
        active.setId(1001L);
        active.setContentVersion(1);
        when(chunkMapper.selectList(any())).thenReturn(List.of(active));
        doAnswer(invocation -> {
            KbDocumentChunk created = invocation.getArgument(0);
            created.setId(2001L);
            return 1;
        }).when(chunkMapper).insert(any(KbDocumentChunk.class));

        when(storageService.download("100/1/a.md"))
                .thenReturn(new ByteArrayInputStream("中值定理".getBytes()));
        when(parserFactory.parsePages(any(), any()))
                .thenReturn(List.of(new DocumentParserFactory.PageText(1, "中值定理正文")));
        when(textSplitter.splitStructured(any()))
                .thenReturn(List.of(new TextSplitter.Segment(
                        "中值定理正文", 1, "微分中值定理", "拉格朗日中值定理", "THEOREM")));
        when(embeddingClient.embed(any())).thenReturn(List.of(new float[]{0.1f, 0.2f, 0.3f, 0.4f}));

        service.processInTransaction(12L);

        verify(vectorStore).upsert(any());
        verify(vectorStore, never()).deleteByChunkIds(any());
        verify(chunkMapper, never()).deleteByIds(any());
    }
}
