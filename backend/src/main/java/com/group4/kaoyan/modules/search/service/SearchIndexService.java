package com.group4.kaoyan.modules.search.service;

import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.client.SearchUnavailableException;
import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.dto.ReindexResult;
import com.group4.kaoyan.modules.school.service.SchoolSearchIndexService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// [精读] 所属任务：全文检索（ES 索引写入与重建）。
// [精读] 文件定位：所有写索引动作都经过这里：局部同步（syncMaterialDoc/syncMaterialKb/syncQuestion，先 deleteByTerm 再 bulk 写入，幂等）、局部删除（deleteMaterialDoc/deleteQuestion）、统一重建入口 reindex。
// [精读] 全量重建流程 reindexVersioned：读 classpath 里的 mapping JSON → 用 {prefix}_v{yyyyMMdd_HHmmss} 建新索引 → 从 MySQL 分页读数据转换并每 500 条 bulk 一次 → refresh → switchAlias 原子切读/写别名 → 删除旧索引；失败不会破坏旧索引，重建期间旧索引仍可查。
// [精读] 易混：局部重建直接写当前写别名且不切索引；全量/按类型重建才切别名。题目只有 APPROVED + PUBLISHED 且有 PRIMARY 知识点才会写入索引。
// [精读] 院校文档：院校和资料切片共用 material 索引（契约要求不新建索引），所以 rebuildMaterials 会同时写入 SchoolSearchIndexService.buildDocs()，否则切别名后院校文档全部丢失。
/**
 * 索引写入与版本化重建。
 *
 * <p>全量重建永远写新索引，校验条数后再原子切换读写别名；局部重建（单文档/单题/单库）
 * 直接写当前写别名，不切索引，避免把别的数据挡在旧版本里。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchIndexService {

    private static final int BULK_BATCH = 500;

    private final SearchIndexDocumentFactory factory;
    private final ElasticsearchSearchClient client;
    private final SearchProperties properties;
    private final SchoolSearchIndexService schoolSearchIndexService;

    // [精读] 幂等同步资料文档：先按 docId 删除旧切片，再重查 MySQL 写入当前 active 版本的切片；文档被撤回/不存在时 docs 为空 → 等价于删除索引。
    /** 幂等的资料同步：先删该 docId 的旧文档，再写当前 active version 的切片。 */
    public long syncMaterialDoc(Long docId) {
        if (docId == null) {
            return 0;
        }
        String index = properties.getMaterialWriteAlias();
        deleteMaterialDocs(index, docId);
        List<SearchIndexDocumentFactory.IndexDoc> docs = factory.materialDocs(null, docId);
        if (docs.isEmpty()) {
            client.refresh(index);
            return 0;
        }
        bulk(index, docs);
        client.refresh(index);
        return docs.size();
    }

    public long syncMaterialKb(Long kbId) {
        if (kbId == null) {
            return 0;
        }
        String index = properties.getMaterialWriteAlias();
        client.deleteByTerm(index, "kbId", kbId);
        List<SearchIndexDocumentFactory.IndexDoc> docs = factory.materialDocs(kbId, null);
        bulk(index, docs);
        client.refresh(index);
        return docs.size();
    }

    /** 幂等的题目同步：未审核/未发布/无 PRIMARY 知识点时等同删除。 */
    public long syncQuestion(Long questionId) {
        if (questionId == null) {
            return 0;
        }
        String index = properties.getQuestionWriteAlias();
        SearchIndexDocumentFactory.IndexDoc doc =
                factory.questionDoc(factory.findQuestion(questionId));
        if (doc == null) {
            client.deleteByTerm(index, "questionId", questionId);
            client.refresh(index);
            return 0;
        }
        bulk(index, List.of(doc));
        client.refresh(index);
        return 1;
    }

    public void deleteMaterialDoc(Long docId) {
        if (docId == null) {
            return;
        }
        deleteMaterialDocs(properties.getMaterialWriteAlias(), docId);
        client.refresh(properties.getMaterialWriteAlias());
    }

    public void deleteQuestion(Long questionId) {
        if (questionId == null) {
            return;
        }
        client.deleteByTerm(properties.getQuestionWriteAlias(), "questionId", questionId);
        client.refresh(properties.getQuestionWriteAlias());
    }

    /**
     * 管理端/消息消费者统一入口：
     * docId 只重建该文档；questionId 只重建该题；kbId 重建知识库；其余全量版本化重建。
     */
    public ReindexResult reindex(ReindexRequest request) {
        long start = System.currentTimeMillis();
        String target = normalizeTarget(request == null ? null : request.target());
        if (request != null && request.docId() != null) {
            long count = syncMaterialDoc(request.docId());
            return new ReindexResult("DOCUMENT", properties.getMaterialWriteAlias(), count,
                    System.currentTimeMillis() - start, properties.getMaterialAlias());
        }
        if (request != null && request.questionId() != null) {
            long count = syncQuestion(request.questionId());
            return new ReindexResult("QUESTION", properties.getQuestionWriteAlias(), count,
                    System.currentTimeMillis() - start, properties.getQuestionAlias());
        }
        if (request != null && request.kbId() != null) {
            long count = syncMaterialKb(request.kbId());
            return new ReindexResult("KB", properties.getMaterialWriteAlias(), count,
                    System.currentTimeMillis() - start, properties.getMaterialAlias());
        }
        return reindexVersioned(target, start);
    }

    // [精读] 版本化重建核心：新索引用带时间戳的版本名；写满并 refresh 后才切别名；旧索引在切别名成功后才尝试删除（失败只影响残留，不影响搜索）。
    private ReindexResult reindexVersioned(String target, long start) {
        if (SearchConstants.REINDEX_QUESTION.equals(target)) {
            return rebuildQuestions(start);
        }
        if (SearchConstants.REINDEX_MATERIAL.equals(target)) {
            return rebuildMaterials(start);
        }
        ReindexResult materials = rebuildMaterials(start);
        ReindexResult questions = rebuildQuestions(start);
        return new ReindexResult(SearchConstants.REINDEX_ALL, materials.indexName(),
                materials.indexedCount() + questions.indexedCount(),
                System.currentTimeMillis() - start, properties.getMaterialAlias());
    }

    private ReindexResult rebuildMaterials(long start) {
        String index = versionName(properties.getMaterialIndexPrefix());
        // [精读] 资料索引里除了资料切片还有院校文档（docType=SCHOOL，契约要求共用索引不新建），
        // 全量重建必须把两侧文档一起写入新索引再校验条数、切别名，否则重建后院校检索会空。
        List<SearchIndexDocumentFactory.IndexDoc> docs =
                new ArrayList<>(factory.materialDocs(null, null));
        docs.addAll(schoolSearchIndexService.buildDocs());
        createAndLoad(index, "elasticsearch/kaoyan_material_v1.json", docs);
        long verified = client.count(index);
        if (verified != docs.size()) {
            client.deleteIndex(index);
            throw new SearchUnavailableException("资料索引条数校验失败：期望 " + docs.size() + "，实际 " + verified);
        }
        switchAlias(properties.getMaterialAlias(), properties.getMaterialWriteAlias(), index);
        log.info("资料索引重建完成 index={} count={} duration={}ms", index, verified,
                System.currentTimeMillis() - start);
        return new ReindexResult(SearchConstants.REINDEX_MATERIAL, index, verified,
                System.currentTimeMillis() - start, properties.getMaterialAlias());
    }

    private ReindexResult rebuildQuestions(long start) {
        String index = versionName(properties.getQuestionIndexPrefix());
        List<SearchIndexDocumentFactory.IndexDoc> docs = new ArrayList<>();
        for (var question : factory.publishedQuestions(null)) {
            SearchIndexDocumentFactory.IndexDoc doc = factory.questionDoc(question);
            if (doc != null) {
                docs.add(doc);
            }
        }
        createAndLoad(index, "elasticsearch/kaoyan_question_v1.json", docs);
        long verified = client.count(index);
        if (verified != docs.size()) {
            client.deleteIndex(index);
            throw new SearchUnavailableException("题目索引条数校验失败：期望 " + docs.size() + "，实际 " + verified);
        }
        switchAlias(properties.getQuestionAlias(), properties.getQuestionWriteAlias(), index);
        log.info("题目索引重建完成 index={} count={} duration={}ms", index, verified,
                System.currentTimeMillis() - start);
        return new ReindexResult(SearchConstants.REINDEX_QUESTION, index, verified,
                System.currentTimeMillis() - start, properties.getQuestionAlias());
    }

    private void createAndLoad(String index, String mappingResource,
                               List<SearchIndexDocumentFactory.IndexDoc> docs) {
        client.createIndex(index, readResource(mappingResource));
        bulk(index, docs);
        client.refresh(index);
    }

    // [精读] 别名原子切换：读别名和写别名都移除旧索引、指向 newIndex；ES aliases API 一次请求内完成，调用方不会查到一半新一半旧的数据。
    private void switchAlias(String readAlias, String writeAlias, String newIndex) {
        Set<String> oldRead = client.aliasIndices(readAlias);
        Set<String> oldWrite = client.aliasIndices(writeAlias);
        client.switchAliases(readAlias, writeAlias, newIndex, oldRead, oldWrite);
    }

    private void bulk(String index, List<SearchIndexDocumentFactory.IndexDoc> docs) {
        if (docs == null || docs.isEmpty()) {
            return;
        }
        for (int from = 0; from < docs.size(); from += BULK_BATCH) {
            int to = Math.min(from + BULK_BATCH, docs.size());
            List<ElasticsearchSearchClient.BulkDoc> batch = docs.subList(from, to).stream()
                    .map(doc -> new ElasticsearchSearchClient.BulkDoc(doc.id(), doc.source()))
                    .toList();
            client.bulk(index, batch, List.of());
        }
    }

    /** 院校文档的 docId 就是院校 id，与知识文档 id 撞号；按 docId 删资料时必须把院校文档排除掉。 */
    private void deleteMaterialDocs(String index, Long docId) {
        client.deleteByTermExcluding(index, "docId", docId,
                "docType", SearchConstants.DOC_TYPE_SCHOOL);
    }

    private static String normalizeTarget(String target) {
        if (target == null || target.isBlank()) {
            return SearchConstants.REINDEX_ALL;
        }
        String value = target.trim().toUpperCase();
        if (!SearchConstants.REINDEX_ALL.equals(value)
                && !SearchConstants.REINDEX_MATERIAL.equals(value)
                && !SearchConstants.REINDEX_QUESTION.equals(value)) {
            throw new IllegalArgumentException("target 只允许 ALL/MATERIAL/QUESTION");
        }
        return value;
    }

    private static String versionName(String prefix) {
        return prefix + "_v" + LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
    }

    private static String readResource(String path) {
        try (var in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("读取 ES mapping 失败：" + path, e);
        }
    }
}
