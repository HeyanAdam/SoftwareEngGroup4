package com.group4.kaoyan.modules.knowledge.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentChunk;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 文档处理流水线：解析 → 全文落库 → 章节切片 → 绑定知识点 → 向量化 → 写 Milvus → 校验 → READY。
 *
 * <p>两个入口：</p>
 * <ul>
 *   <li>{@link #process(Long)}：本地/兼容路径，异步执行，失败自行置 FAILED；</li>
 *   <li>{@link #processInTransaction(Long)}：MQ 消费路径，与任务状态更新同一事务，
 *       失败直接抛出由消费者回滚 + 重试。</li>
 * </ul>
 *
 * <p>重试语义（契约 14）：新切片与新向量全部写成功后才删除旧切片、旧向量，
 * 已发布文档在重试过程中旧版本始终可被检索；失败时清理本轮新写入数据，旧版本不受影响。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentProcessService {

    private final DocumentMapper documentMapper;
    private final ChunkMapper chunkMapper;
    private final KbMapper kbMapper;
    private final DocumentKnowledgePointMapper docKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final KnowledgePointAliasMapper aliasMapper;
    private final StorageService storageService;
    private final DocumentParserFactory parserFactory;
    private final TextSplitter textSplitter;
    private final EmbeddingClient embeddingClient;
    private final VectorStore vectorStore;
    private final AiProperties props;
    private final DocumentFailureRecorder failureRecorder;

    @Async("documentExecutor")
    public void process(Long docId) {
        try {
            runPipeline(docId);
        } catch (Exception e) {
            log.error("文档处理失败 docId={}", docId, e);
            failureRecorder.record(docId, brief(e.getMessage()));
        }
    }

    /** MQ 消费入口：整个流水线与任务 SUCCEEDED 在同一事务里，失败整体回滚。 */
    @Transactional(rollbackFor = Exception.class)
    public void processInTransaction(Long docId) {
        try {
            runPipeline(docId);
        } catch (RuntimeException | Error e) {
            // 事务此刻尚未回滚，状态补写要等回滚完成后再用独立事务执行
            failureRecorder.record(docId, brief(e.getMessage()));
            throw e;
        }
    }

    private void runPipeline(Long docId) {
        KbDocument doc = documentMapper.selectById(docId);
        if (doc == null) {
            throw new BizException(404, "文档不存在：" + docId);
        }
        KbKnowledgeBase kb = kbMapper.selectById(doc.getKbId());
        String subject = resolveSubject(doc, kb);
        int contentVersion = doc.getProcessingContentVersion() == null
                ? 1 : doc.getProcessingContentVersion();

        // 记录旧切片：新版本全部成功后再清理，保证已发布文档重试期间可检索
        List<KbDocumentChunk> olds = chunkMapper.selectList(Wrappers.<KbDocumentChunk>lambdaQuery()
                .select(KbDocumentChunk::getId, KbDocumentChunk::getContentVersion)
                .eq(KbDocumentChunk::getDocId, docId));
        List<Long> oldChunkIds = olds.stream().map(KbDocumentChunk::getId).toList();

        updateStatus(docId, KnowledgeConstants.DOC_PARSING, null);
        List<DocumentParserFactory.PageText> pages;
        try (InputStream in = storageService.download(doc.getObjectKey())) {
            pages = parserFactory.parsePages(in, doc.getFileExt());
        } catch (Exception e) {
            throw new BizException("下载或解析文档失败：" + e.getMessage());
        }
        String text = join(pages);
        if (text.isBlank()) {
            throw new BizException("PDF 无文本内容：未启用 OCR，请上传可复制文本的版本");
        }

        KbDocument meta = new KbDocument();
        meta.setId(docId);
        meta.setRawText(text);
        meta.setContentHash(DigestUtil.md5Hex(text));
        meta.setSubject(doc.getSubject() == null ? subject : doc.getSubject());
        meta.setUpdateTime(LocalDateTime.now());
        documentMapper.updateById(meta);
        updateStatus(docId, KnowledgeConstants.DOC_SPLITTING, null);
        List<TextSplitter.Segment> segments = textSplitter.splitStructured(toSplitterPages(pages));
        if (segments.isEmpty()) {
            throw new BizException("切片结果为空：文档可能没有可识别正文");
        }

        KnowledgePointBinder binder = loadBinder(docId);

        List<KbDocumentChunk> chunks = new ArrayList<>(segments.size());
        List<Long> createdChunkIds = new ArrayList<>(segments.size());
        try {
            for (int i = 0; i < segments.size(); i++) {
                TextSplitter.Segment s = segments.get(i);
                KbDocumentChunk c = new KbDocumentChunk();
                c.setDocId(docId);
                c.setKbId(doc.getKbId());
                c.setUserId(doc.getUserId());
                c.setChunkIndex(i);
                c.setContentVersion(contentVersion);
                c.setContent(s.content());
                c.setCharCount(s.content().length());
                c.setPageNo(s.pageNo());
                c.setChapter(clip(s.chapter(), 255));
                c.setHeading(clip(s.heading(), 255));
                c.setContentType(s.contentType());
                c.setKnowledgePointId(binder.match(s.content(), s.heading()));
                c.setCreateTime(LocalDateTime.now());
                chunkMapper.insert(c);
                createdChunkIds.add(c.getId());
                c.setMilvusId(c.getId());
                chunkMapper.updateById(c);
                chunks.add(c);
            }
        } catch (Exception e) {
            cleanupNewChunks(createdChunkIds);
            throw e;
        }

        updateStatus(docId, KnowledgeConstants.DOC_EMBEDDING, null);
        try {
            embedAndIndex(docId, doc, subject, chunks);
        } catch (Exception e) {
            cleanupNewChunks(createdChunkIds);
            vectorStore.deleteByChunkIds(createdChunkIds);
            throw e;
        }

        // 新版本已生成。已发布文档继续保留 activeContentVersion 对应的旧切片，
        // 由 publish() 在检索测试通过后完成切换；草稿则直接清理无用旧版本。
        int activeVersion = doc.getActiveContentVersion() == null ? 0 : doc.getActiveContentVersion();
        boolean keepActiveVersion = KnowledgeConstants.PUBLISH_PUBLISHED.equals(doc.getPublishStatus())
                && activeVersion > 0;
        List<Long> cleanupIds = olds.stream()
                .filter(c -> !keepActiveVersion
                        || c.getContentVersion() == null
                        || c.getContentVersion() != activeVersion)
                .map(KbDocumentChunk::getId)
                .toList();
        if (!cleanupIds.isEmpty()) {
            vectorStore.deleteByChunkIds(cleanupIds);
            chunkMapper.deleteByIds(cleanupIds);
        }

        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .set(KbDocument::getChunkCount, chunks.size())
                .set(KbDocument::getStatus, KnowledgeConstants.DOC_READY)
                .set(KbDocument::getErrorMsg, null)
                .set(KbDocument::getSubject, subject)
                .set(KbDocument::getRetrievalTestVersion, null)
                .set(KbDocument::getRetrievalTestTime, null)
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));
        log.info("文档处理完成 docId={}，科目={}，版本={}，切片数={}，保留旧切片={}，清理旧切片={}",
                docId, subject, contentVersion, chunks.size(),
                oldChunkIds.size() - cleanupIds.size(), cleanupIds.size());
    }

    private void embedAndIndex(Long docId, KbDocument doc, String subject,
                               List<KbDocumentChunk> chunks) {
        int batchSize = Math.max(1, props.getEmbedding().getBatchSize());
        int dimension = props.getEmbedding().getDimension();
        for (int from = 0; from < chunks.size(); from += batchSize) {
            List<KbDocumentChunk> part = chunks.subList(from, Math.min(chunks.size(), from + batchSize));
            List<String> inputs = new ArrayList<>();
            for (KbDocumentChunk c : part) {
                inputs.add(c.getContent());
            }
            List<float[]> vectors = embeddingClient.embed(inputs);
            if (vectors.size() != part.size()) {
                throw new BizException("Embedding 返回的向量数量与切片数量不一致：" + vectors.size()
                        + " != " + part.size());
            }
            List<VectorStore.VectorRecord> records = new ArrayList<>();
            for (int i = 0; i < part.size(); i++) {
                KbDocumentChunk c = part.get(i);
                float[] v = vectors.get(i);
                if (v == null || v.length != dimension) {
                    throw new BizException("向量维度不一致：期望 " + dimension + "，实际 "
                            + (v == null ? 0 : v.length));
                }
                records.add(new VectorStore.VectorRecord(
                        c.getId(), v, c.getId(), docId,
                        c.getKbId(), c.getUserId(), c.getContent(), doc.getOriginalFilename(),
                        subject == null ? "" : subject,
                        c.getKnowledgePointId() == null ? 0L : c.getKnowledgePointId(),
                        c.getPageNo() == null ? -1 : c.getPageNo(),
                        c.getChapter() == null ? "" : c.getChapter(),
                        c.getContentType() == null ? "" : c.getContentType()));
            }
            try {
                vectorStore.upsert(records);
            } catch (Exception e) {
                throw new BizException(ErrorCode.SERVER_ERROR,
                        "Milvus 写入失败：" + e.getMessage());
            }
            log.debug("已写入 Milvus：docId={}，batch={}-{}", docId, from, from + part.size() - 1);
        }
        log.info("向量写入完成 docId={}，切片={}，批次大小={}", docId, chunks.size(), batchSize);
    }

    private void cleanupNewChunks(List<Long> createdChunkIds) {
        if (createdChunkIds == null || createdChunkIds.isEmpty()) {
            return;
        }
        try {
            chunkMapper.deleteByIds(createdChunkIds);
        } catch (Exception e) {
            log.warn("清理本轮新切片失败：{}", e.getMessage());
        }
    }

    // ---------- 知识点绑定 ----------

    private record Binding(long kpId, String key) {
    }

    /** 文档知识点绑定器：单 PRIMARY 直接全量绑定，多 PRIMARY 时按名称/别名匹配 */
    private static final class KnowledgePointBinder {

        private final long singleKpId;
        private final List<Binding> bindings;

        KnowledgePointBinder(long singleKpId, List<Binding> bindings) {
            this.singleKpId = singleKpId;
            this.bindings = bindings;
        }

        Long match(String content, String heading) {
            if (singleKpId > 0) {
                return singleKpId;
            }
            if (bindings.isEmpty()) {
                return null;
            }
            String probe = (heading == null ? "" : heading) + "\n" + content;
            for (Binding b : bindings) {
                if (b.key() != null && !b.key().isBlank() && probe.contains(b.key())) {
                    return b.kpId();
                }
            }
            return null;
        }
    }

    private KnowledgePointBinder loadBinder(Long docId) {
        List<KbDocumentKnowledgePoint> relations = docKpMapper.selectList(
                Wrappers.<KbDocumentKnowledgePoint>lambdaQuery()
                        .eq(KbDocumentKnowledgePoint::getDocumentId, docId)
                        .eq(KbDocumentKnowledgePoint::getRelationType,
                                KnowledgeConstants.RELATION_PRIMARY));
        if (relations.isEmpty()) {
            return new KnowledgePointBinder(0, List.of());
        }
        List<Long> kpIds = relations.stream()
                .map(KbDocumentKnowledgePoint::getKnowledgePointId).distinct().toList();
        if (kpIds.size() == 1) {
            return new KnowledgePointBinder(kpIds.get(0), List.of());
        }
        List<KnowledgePoint> kps = knowledgePointMapper.selectList(
                Wrappers.<KnowledgePoint>lambdaQuery().in(KnowledgePoint::getId, kpIds));
        Map<Long, String> names = new HashMap<>();
        for (KnowledgePoint kp : kps) {
            names.put(kp.getId(), kp.getName());
        }
        List<KnowledgePointAlias> aliases = aliasMapper.selectList(
                Wrappers.<KnowledgePointAlias>lambdaQuery()
                        .in(KnowledgePointAlias::getKnowledgePointId, kpIds));
        List<Binding> bindings = new ArrayList<>();
        names.forEach((id, name) -> bindings.add(new Binding(id, name)));
        aliases.forEach(a -> bindings.add(new Binding(a.getKnowledgePointId(), a.getAlias())));
        return new KnowledgePointBinder(0, bindings);
    }

    // ---------- 工具 ----------

    private static List<TextSplitter.Page> toSplitterPages(List<DocumentParserFactory.PageText> pages) {
        List<TextSplitter.Page> list = new ArrayList<>(pages.size());
        for (DocumentParserFactory.PageText p : pages) {
            list.add(new TextSplitter.Page(p.pageNo(), p.text()));
        }
        return list;
    }

    private static String join(List<DocumentParserFactory.PageText> pages) {
        StringBuilder sb = new StringBuilder();
        for (DocumentParserFactory.PageText p : pages) {
            sb.append(p.text()).append('\n');
        }
        return sb.toString().trim();
    }

    private static String resolveSubject(KbDocument doc, KbKnowledgeBase kb) {
        if (doc.getSubject() != null && !doc.getSubject().isBlank()) {
            return doc.getSubject();
        }
        if (kb != null && kb.getSubject() != null && !kb.getSubject().isBlank()) {
            return kb.getSubject();
        }
        return KnowledgeConstants.SUBJECT_MATH1;
    }

    private static String clip(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private void updateStatus(Long docId, String status, String errorMsg) {
        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .set(KbDocument::getStatus, status)
                .set(KbDocument::getErrorMsg, errorMsg)
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));
    }

    private static String brief(String msg) {
        if (msg == null) {
            return "未知错误";
        }
        return msg.length() <= 900 ? msg : msg.substring(0, 900);
    }
}
