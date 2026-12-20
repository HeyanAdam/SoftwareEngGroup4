package com.group4.kaoyan.modules.admin.knowledge.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.admin.knowledge.dto.VoSupport;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 文档与切片管理（契约 11.3、11.4）。
 *
 * <p>发布门禁：文档必须是 READY、所属知识库已发布、至少绑定一个 PRIMARY 知识点、
 * 且存在切片；未绑定知识点的文档不能发布（契约 14）。</p>
 */
// [精读] 所属任务：全文检索（外部接入点：内容管理写侧同步）。
// [精读] 文件定位：文档元数据修改、发布、撤回、切片修改、删除等写操作在业务事务内调用 SearchIndexSyncProducer.materialUpsert / materialDelete，只写 sys_message_outbox，不直接写 ES；由 Outbox → RabbitMQ → SearchIndexSyncConsumer 幂等落到索引（以当前发布状态为准）。
// [精读] 易混：撤回/删除走 materialDelete；未发布或已撤回的文档即使调 materialUpsert，消费者按当前状态也会把旧切片删掉。
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentAdminService {

    private final DocumentMapper documentMapper;
    private final ChunkMapper chunkMapper;
    private final KbMapper kbMapper;
    private final DocumentKnowledgePointMapper docKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final KnowledgeService knowledgeService;
    private final VectorStore vectorStore;
    private final EmbeddingClient embeddingClient;
    private final AiProperties props;
    private final SearchIndexSyncProducer searchIndexSyncProducer;

    // ---------- DTO ----------

    public record KpRef(Long id, String code, String name) {
    }

    public record DocVO(Long id, Long kbId, String originalFilename, String fileExt, Long fileSize,
                        String subject, String docType, String sourceName, String sourceUrl,
                        String authority, Integer examYear, List<KpRef> knowledgePoints,
                        Integer chunkCount, String status, String publishStatus, String errorMsg,
                        String createTime, String updateTime) {
    }

    public record ChunkVO(Long id, Integer chunkIndex, String content, Long knowledgePointId,
                          String knowledgePointName, Integer pageNo, String chapter, String heading,
                          String contentType, Long milvusId) {
    }

    public record UpdateReq(
            @Size(max = 32, message = "科目不能超过 32 位")
            String subject,
            @Size(max = 32, message = "文档类型不能超过 32 位")
            String docType,
            @Size(max = 255, message = "来源名称不能超过 255 位")
            String sourceName,
            @Size(max = 1000, message = "来源地址不能超过 1000 位")
            String sourceUrl,
            @Size(max = 32, message = "权威级别不能超过 32 位")
            String authority,
            @Min(value = 1900, message = "年份不合法") @Max(value = 2100, message = "年份不合法")
            Integer examYear) {
    }

    public record Relation(
            @Positive(message = "知识点 ID 必须大于 0")
            Long knowledgePointId,
            @Size(max = 16, message = "关系类型不能超过 16 位")
            String relationType,
            @PositiveOrZero(message = "权重不能为负数")
            BigDecimal weight) {
    }

    public record BindReq(
            @Size(max = 100, message = "知识点不能超过 100 个")
            List<@Positive Long> knowledgePointIds,
            @Valid
            @Size(max = 100, message = "知识点关系不能超过 100 个")
            List<Relation> relations) {
    }

    public record ChunkUpdateReq(
            @NotBlank(message = "切片内容不能为空")
            @Size(max = 100000, message = "切片内容不能超过 100000 字")
            String content,
            @Positive(message = "知识点 ID 必须大于 0")
            Long knowledgePointId,
            @PositiveOrZero(message = "页码不能为负数")
            Integer pageNo,
            @Size(max = 255, message = "章节不能超过 255 位")
            String chapter,
            @Size(max = 255, message = "标题不能超过 255 位")
            String heading,
            @Size(max = 32, message = "内容类型不能超过 32 位")
            String contentType) {
    }

    // ---------- 文档 ----------

    public R.PageData<DocVO> list(Long kbId, long pageNum, long pageSize) {
        requireKb(kbId);
        IPage<KbDocument> p = documentMapper.selectPage(newPage(pageNum, pageSize),
                Wrappers.<KbDocument>lambdaQuery()
                        .eq(KbDocument::getKbId, kbId)
                        .orderByDesc(KbDocument::getId));
        List<DocVO> list = p.getRecords().stream().map(this::toVo).toList();
        return R.PageData.of(p.getTotal(), list, p.getCurrent(), p.getSize());
    }

    public DocVO get(Long docId) {
        return toVo(requireDoc(docId));
    }

    public DocVO upload(Long kbId, MultipartFile file, KnowledgeService.UploadMeta meta) {
        KbDocument doc = knowledgeService.upload(kbId, file, meta);
        return toVo(documentMapper.selectById(doc.getId()));
    }

    /** 更新文档元数据；科目变化且文档已 READY 时自动重跑流水线同步 Milvus 元数据 */
    @Transactional(rollbackFor = Exception.class)
    public DocVO updateMeta(Long docId, UpdateReq req) {
        KbDocument doc = requireDoc(docId);
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        String subject = req.subject();
        if (subject != null && subject.isBlank()) {
            subject = null;
        }
        if (subject != null && !KnowledgeConstants.SUBJECTS.contains(subject.trim())) {
            throw new BizException("不支持的科目：" + subject);
        }
        String docType = normalize(req.docType(), KnowledgeConstants.DOC_TYPES, "文档类型");
        String authority = normalize(req.authority(), KnowledgeConstants.AUTHORITIES, "权威级别");
        String finalSubject = subject == null ? doc.getSubject() : subject.trim();

        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .set(KbDocument::getSubject, finalSubject)
                .set(KbDocument::getDocType, docType == null ? doc.getDocType() : docType)
                .set(KbDocument::getSourceName, req.sourceName() == null ? doc.getSourceName() : req.sourceName())
                .set(KbDocument::getSourceUrl, req.sourceUrl() == null ? doc.getSourceUrl() : req.sourceUrl())
                .set(KbDocument::getAuthority, authority == null ? doc.getAuthority() : authority)
                .set(KbDocument::getExamYear, req.examYear() == null ? doc.getExamYear() : req.examYear())
                .set(KbDocument::getRetrievalTestVersion, null)
                .set(KbDocument::getRetrievalTestTime, null)
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));

        boolean subjectChanged = !java.util.Objects.equals(doc.getSubject(), finalSubject);
        if (subjectChanged && KnowledgeConstants.DOC_READY.equals(doc.getStatus())) {
            log.info("文档科目变更，自动重跑流水线以同步向量元数据：docId={} {} -> {}",
                    docId, doc.getSubject(), finalSubject);
            reparseAfterCommit(docId);
        }
        // 元数据变化（标题/科目/来源）会改变搜索结果，写 outbox 让消费者按当前发布状态重写索引
        searchIndexSyncProducer.materialUpsert(docId);
        return get(docId);
    }

    /** 绑定文档知识点：传 relations 时按关系写，否则 knowledgePointIds 一律按 PRIMARY 处理 */
    @Transactional(rollbackFor = Exception.class)
    public DocVO bindKnowledgePoints(Long docId, BindReq req) {
        KbDocument doc = requireDoc(docId);
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        List<Relation> relations = new ArrayList<>();
        if (req.relations() != null && !req.relations().isEmpty()) {
            relations.addAll(req.relations());
        } else if (req.knowledgePointIds() != null) {
            for (Long id : req.knowledgePointIds()) {
                relations.add(new Relation(id, KnowledgeConstants.RELATION_PRIMARY, BigDecimal.ONE));
            }
        }
        for (Relation r : relations) {
            if (r.knowledgePointId() == null || r.knowledgePointId() <= 0) {
                throw new BizException("知识点 ID 非法：" + r.knowledgePointId());
            }
            KnowledgePoint point = knowledgePointMapper.selectById(r.knowledgePointId());
            if (point == null) {
                throw new BizException(404, "知识点不存在：" + r.knowledgePointId());
            }
            if (!java.util.Objects.equals(doc.getSubject(),
                    point.getSubject())) {
                throw new BizException("知识点科目与文档不一致：" + r.knowledgePointId());
            }
            String type = r.relationType() == null ? KnowledgeConstants.RELATION_PRIMARY
                    : r.relationType().trim().toUpperCase();
            if (!KnowledgeConstants.RELATION_TYPES.contains(type)) {
                throw new BizException("关系类型非法：" + r.relationType());
            }
        }
        docKpMapper.deleteByDocumentId(docId);
        for (Relation r : relations) {
            KbDocumentKnowledgePoint entity = new KbDocumentKnowledgePoint();
            entity.setDocumentId(docId);
            entity.setKnowledgePointId(r.knowledgePointId());
            entity.setRelationType(r.relationType() == null
                    ? KnowledgeConstants.RELATION_PRIMARY : r.relationType().trim().toUpperCase());
            entity.setWeight(r.weight() == null ? BigDecimal.ONE : r.weight());
            docKpMapper.insert(entity);
        }
        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .set(KbDocument::getRetrievalTestVersion, null)
                .set(KbDocument::getRetrievalTestTime, null)
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));
        if (KnowledgeConstants.DOC_READY.equals(doc.getStatus())) {
            reparseAfterCommit(docId);
        }
        searchIndexSyncProducer.materialUpsert(docId);
        return get(docId);
    }

    public void reparse(Long docId) {
        requireDoc(docId);
        knowledgeService.reparse(docId);
    }

    @Transactional(rollbackFor = Exception.class)
    public DocVO publish(Long docId) {
        KbDocument doc = requireDoc(docId);
        int processingVersion = versionOf(doc.getProcessingContentVersion());
        if (KnowledgeConstants.PUBLISH_PUBLISHED.equals(doc.getPublishStatus())
                && versionOf(doc.getActiveContentVersion()) == processingVersion) {
            cleanupObsoleteChunks(docId, processingVersion);
            return toVo(doc);
        }
        if (!KnowledgeConstants.DOC_READY.equals(doc.getStatus())) {
            throw new BizException("文档尚未处理完成（当前状态 " + doc.getStatus() + "），不能发布");
        }
        if (doc.getSubject() == null || doc.getSubject().isBlank()) {
            throw new BizException("文档科目为空，不能发布");
        }
        KbKnowledgeBase kb = requireKb(doc.getKbId());
        if (!KnowledgeConstants.PUBLISH_PUBLISHED.equals(kb.getPublishStatus())) {
            throw new BizException("所属知识库未发布，不能发布文档");
        }
        List<Long> primaries = primaryKnowledgePointIds(docId);
        if (primaries.isEmpty()) {
            throw new BizException("文档未绑定 PRIMARY 知识点，不能发布");
        }
        long chunkCount = chunkMapper.selectCount(Wrappers.<KbDocumentChunk>lambdaQuery()
                .eq(KbDocumentChunk::getDocId, docId)
                .eq(KbDocumentChunk::getContentVersion, processingVersion));
        if (chunkCount == 0) {
            throw new BizException("文档没有切片，不能发布");
        }
        long boundChunkCount = chunkMapper.selectCount(Wrappers.<KbDocumentChunk>lambdaQuery()
                .eq(KbDocumentChunk::getDocId, docId)
                .eq(KbDocumentChunk::getContentVersion, processingVersion)
                .isNotNull(KbDocumentChunk::getKnowledgePointId));
        if (boundChunkCount == 0) {
            throw new BizException("文档切片尚未绑定知识点，不能发布");
        }
        if (versionOf(doc.getRetrievalTestVersion()) != processingVersion) {
            throw new BizException("当前版本尚未通过检索测试，不能发布");
        }
        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .set(KbDocument::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED)
                .set(KbDocument::getActiveContentVersion, processingVersion)
                .set(KbDocument::getChunkCount, (int) chunkCount)
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));
        cleanupObsoleteChunks(docId, processingVersion);
        searchIndexSyncProducer.materialUpsert(docId);
        log.info("文档已发布 docId={}，切片={}，知识点={}", docId, chunkCount, primaries);
        return get(docId);
    }

    public DocVO unpublish(Long docId) {
        KbDocument doc = requireDoc(docId);
        if (KnowledgeConstants.PUBLISH_ARCHIVED.equals(doc.getPublishStatus())) {
            return toVo(doc);
        }
        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .set(KbDocument::getPublishStatus, KnowledgeConstants.PUBLISH_ARCHIVED)
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));
        searchIndexSyncProducer.materialDelete(docId);
        log.info("文档已撤回 docId={}", docId);
        return get(docId);
    }

    public void delete(Long docId) {
        requireDoc(docId);
        knowledgeService.deleteDocument(docId);
    }

    // ---------- 切片 ----------

    public List<ChunkVO> chunks(Long docId) {
        KbDocument doc = requireDoc(docId);
        List<KbDocumentChunk> chunks = chunkMapper.selectList(Wrappers.<KbDocumentChunk>lambdaQuery()
                .eq(KbDocumentChunk::getDocId, docId)
                .eq(KbDocumentChunk::getContentVersion, versionOf(doc.getProcessingContentVersion()))
                .orderByAsc(KbDocumentChunk::getChunkIndex));
        Map<Long, String> kpNames = knowledgePointNames(chunks.stream()
                .map(KbDocumentChunk::getKnowledgePointId).filter(java.util.Objects::nonNull)
                .distinct().toList());
        return chunks.stream().map(c -> {
            Long kpId = c.getKnowledgePointId();
            // 切片可能没绑知识点，Map.of() 这类不可变 Map 对 null 键会直接抛 NPE
            return new ChunkVO(c.getId(), c.getChunkIndex(), c.getContent(), kpId,
                    kpId == null ? null : kpNames.get(kpId), c.getPageNo(), c.getChapter(),
                    c.getHeading(), c.getContentType(), c.getMilvusId());
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public ChunkVO updateChunk(Long docId, Long chunkId, ChunkUpdateReq req) {
        KbDocument doc = requireDoc(docId);
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        KbDocumentChunk chunk = chunkMapper.selectById(chunkId);
        if (chunk == null || !docId.equals(chunk.getDocId())) {
            throw new BizException(404, "切片不存在：" + chunkId);
        }
        if (req.knowledgePointId() != null && req.knowledgePointId() <= 0) {
            throw new BizException("知识点 ID 非法：" + req.knowledgePointId());
        }
        if (req.knowledgePointId() != null) {
            KnowledgePoint point = knowledgePointMapper.selectById(req.knowledgePointId());
            if (point == null) {
                throw new BizException(404, "知识点不存在：" + req.knowledgePointId());
            }
            if (!java.util.Objects.equals(doc.getSubject(), point.getSubject())) {
                throw new BizException("知识点科目与文档不一致：" + req.knowledgePointId());
            }
        }
        String contentType = normalize(req.contentType(), KnowledgeConstants.CONTENT_TYPES, "内容类型");
        String content = req.content() == null ? chunk.getContent() : req.content().trim();
        if (content.isEmpty()) {
            throw new BizException("切片内容不能为空");
        }
        chunkMapper.update(null, Wrappers.<KbDocumentChunk>lambdaUpdate()
                .eq(KbDocumentChunk::getId, chunkId)
                .set(KbDocumentChunk::getContent, content)
                .set(KbDocumentChunk::getCharCount, content.length())
                .set(req.knowledgePointId() != null, KbDocumentChunk::getKnowledgePointId, req.knowledgePointId())
                .set(req.pageNo() != null, KbDocumentChunk::getPageNo, req.pageNo())
                .set(req.chapter() != null, KbDocumentChunk::getChapter, req.chapter())
                .set(req.heading() != null, KbDocumentChunk::getHeading, req.heading())
                .set(contentType != null, KbDocumentChunk::getContentType, contentType));

        boolean changesServingVersion = KnowledgeConstants.PUBLISH_PUBLISHED.equals(doc.getPublishStatus())
                && versionOf(doc.getActiveContentVersion()) == versionOf(chunk.getContentVersion());
        documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .set(KbDocument::getRetrievalTestVersion, null)
                .set(KbDocument::getRetrievalTestTime, null)
                .set(changesServingVersion, KbDocument::getPublishStatus,
                        KnowledgeConstants.PUBLISH_ARCHIVED)
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));
        if (changesServingVersion) {
            // 正在服务的切片被改后文档自动撤回，必须同步移出搜索索引
            searchIndexSyncProducer.materialDelete(docId);
        }

        KbDocumentChunk updated = chunkMapper.selectById(chunkId);
        // 切片内容或元数据变更后必须重建这条向量，否则 Milvus 里还是旧内容
        if (KnowledgeConstants.DOC_READY.equals(doc.getStatus())) {
            reembed(doc, updated);
        }
        String kpName = updated.getKnowledgePointId() == null ? null
                : knowledgePointNames(List.of(updated.getKnowledgePointId()))
                .get(updated.getKnowledgePointId());
        return new ChunkVO(updated.getId(), updated.getChunkIndex(), updated.getContent(),
                updated.getKnowledgePointId(), kpName, updated.getPageNo(), updated.getChapter(),
                updated.getHeading(), updated.getContentType(), updated.getMilvusId());
    }

    private void reembed(KbDocument doc, KbDocumentChunk chunk) {
        float[] vector = embeddingClient.embedOne(chunk.getContent());
        if (vector == null || vector.length != props.getEmbedding().getDimension()) {
            throw new BizException("向量维度不一致：期望 " + props.getEmbedding().getDimension()
                    + "，实际 " + (vector == null ? 0 : vector.length));
        }
        vectorStore.upsert(List.of(new VectorStore.VectorRecord(
                chunk.getId(), vector, chunk.getId(), doc.getId(), chunk.getKbId(), chunk.getUserId(),
                chunk.getContent(), doc.getOriginalFilename(),
                doc.getSubject() == null ? "" : doc.getSubject(),
                chunk.getKnowledgePointId() == null ? 0L : chunk.getKnowledgePointId(),
                chunk.getPageNo() == null ? -1 : chunk.getPageNo(),
                chunk.getChapter() == null ? "" : chunk.getChapter(),
                chunk.getContentType() == null ? "" : chunk.getContentType())));
    }

    // ---------- 内部 ----------

    private void cleanupObsoleteChunks(Long docId, int activeVersion) {
        List<Long> obsoleteIds = chunkMapper.selectList(Wrappers.<KbDocumentChunk>lambdaQuery()
                        .select(KbDocumentChunk::getId)
                        .eq(KbDocumentChunk::getDocId, docId)
                        .ne(KbDocumentChunk::getContentVersion, activeVersion))
                .stream().map(KbDocumentChunk::getId).toList();
        if (obsoleteIds.isEmpty()) {
            return;
        }
        vectorStore.deleteByChunkIds(obsoleteIds);
        chunkMapper.deleteByIds(obsoleteIds);
    }

    private static int versionOf(Integer version) {
        return version == null ? 0 : version;
    }

    private void reparseAfterCommit(Long docId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    knowledgeService.reparse(docId);
                }
            });
            return;
        }
        knowledgeService.reparse(docId);
    }

    private List<Long> primaryKnowledgePointIds(Long docId) {
        return docKpMapper.selectList(Wrappers.<KbDocumentKnowledgePoint>lambdaQuery()
                        .eq(KbDocumentKnowledgePoint::getDocumentId, docId)
                        .eq(KbDocumentKnowledgePoint::getRelationType, KnowledgeConstants.RELATION_PRIMARY))
                .stream().map(KbDocumentKnowledgePoint::getKnowledgePointId).distinct().toList();
    }

    private Map<Long, String> knowledgePointNames(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return knowledgePointMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                        .in(KnowledgePoint::getId, ids)).stream()
                .collect(Collectors.toMap(KnowledgePoint::getId, KnowledgePoint::getName));
    }

    private DocVO toVo(KbDocument doc) {
        List<KbDocumentKnowledgePoint> relations = docKpMapper.selectList(
                Wrappers.<KbDocumentKnowledgePoint>lambdaQuery()
                        .eq(KbDocumentKnowledgePoint::getDocumentId, doc.getId()));
        Map<Long, String> names = new HashMap<>();
        List<KpRef> refs = new ArrayList<>();
        if (!relations.isEmpty()) {
            Map<Long, KnowledgePoint> kps = knowledgePointMapper.selectList(
                            Wrappers.<KnowledgePoint>lambdaQuery()
                                    .in(KnowledgePoint::getId, relations.stream()
                                            .map(KbDocumentKnowledgePoint::getKnowledgePointId).toList()))
                    .stream().collect(Collectors.toMap(KnowledgePoint::getId, k -> k));
            for (KbDocumentKnowledgePoint rel : relations) {
                KnowledgePoint kp = kps.get(rel.getKnowledgePointId());
                if (kp != null) {
                    refs.add(new KpRef(kp.getId(), kp.getCode(), kp.getName()));
                    names.put(kp.getId(), kp.getName());
                }
            }
        }
        return new DocVO(doc.getId(), doc.getKbId(), doc.getOriginalFilename(), doc.getFileExt(),
                doc.getFileSize(), doc.getSubject(), doc.getDocType(), doc.getSourceName(),
                doc.getSourceUrl(), doc.getAuthority(), doc.getExamYear(), refs, doc.getChunkCount(),
                doc.getStatus(), doc.getPublishStatus(), doc.getErrorMsg(),
                VoSupport.iso(doc.getCreateTime()), VoSupport.iso(doc.getUpdateTime()));
    }

    private KbDocument requireDoc(Long docId) {
        KbDocument doc = documentMapper.selectById(docId);
        if (doc == null) {
            throw new BizException(404, "文档不存在：" + docId);
        }
        return doc;
    }

    private KbKnowledgeBase requireKb(Long kbId) {
        KbKnowledgeBase kb = kbMapper.selectById(kbId);
        if (kb == null) {
            throw new BizException(404, "知识库不存在：" + kbId);
        }
        return kb;
    }

    private static String normalize(String value, java.util.Set<String> allowed, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim().toUpperCase();
        if (!allowed.contains(v)) {
            throw new BizException(label + "非法：" + value);
        }
        return v;
    }

    private static Page<KbDocument> newPage(long pageNum, long pageSize) {
        return new Page<>(Math.max(1, pageNum), Math.max(1, Math.min(200, pageSize)));
    }
}
