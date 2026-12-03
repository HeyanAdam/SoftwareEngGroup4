package com.group4.kaoyan.modules.search.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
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
import com.group4.kaoyan.modules.search.SearchConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 把 MySQL 业务数据转成 ES 文档。
 *
 * <p>题目只写题干和知识点，答案/解析永远不进入学生搜索索引；资料只写当前
 * {@code active_content_version} 的切片，草稿和旧版本切片不会混进来。</p>
 */
@Component
@RequiredArgsConstructor
public class SearchIndexDocumentFactory {

    private final DocumentMapper documentMapper;
    private final ChunkMapper chunkMapper;
    private final DocumentKnowledgePointMapper docKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;

    public record IndexDoc(String id, Map<String, Object> source) {
    }

    public List<IndexDoc> materialDocs(Long kbId, Long docId) {
        List<KbDocument> docs = documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                .eq(kbId != null, KbDocument::getKbId, kbId)
                .eq(docId != null, KbDocument::getId, docId)
                .eq(KbDocument::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED)
                .orderByAsc(KbDocument::getId));
        if (docs.isEmpty()) {
            return List.of();
        }
        List<IndexDoc> result = new ArrayList<>();
        Map<Long, List<Long>> docKpIds = loadDocKpIds(docs);
        Map<Long, String> kpNames = loadKpNames(docKpIds.values().stream()
                .flatMap(List::stream).collect(Collectors.toSet()));
        for (KbDocument doc : docs) {
            int activeVersion = doc.getActiveContentVersion() == null ? 0 : doc.getActiveContentVersion();
            if (activeVersion <= 0) {
                continue;
            }
            List<KbDocumentChunk> chunks = chunkMapper.selectList(Wrappers.<KbDocumentChunk>lambdaQuery()
                    .eq(KbDocumentChunk::getDocId, doc.getId())
                    .eq(KbDocumentChunk::getContentVersion, activeVersion)
                    .orderByAsc(KbDocumentChunk::getChunkIndex));
            for (KbDocumentChunk chunk : chunks) {
                Set<Long> chunkKpIds = new LinkedHashSet<>(docKpIds.getOrDefault(doc.getId(), List.of()));
                if (chunk.getKnowledgePointId() != null) {
                    chunkKpIds.add(chunk.getKnowledgePointId());
                }
                String resultType = "KNOWLEDGE_CARD".equals(doc.getDocType())
                        ? SearchConstants.RESULT_KNOWLEDGE_CARD : SearchConstants.RESULT_LECTURE;
                Map<String, Object> source = new java.util.LinkedHashMap<>();
                source.put("id", materialId(doc.getId(), chunk.getId()));
                source.put("kbId", doc.getKbId());
                source.put("docId", doc.getId());
                source.put("chunkId", chunk.getId());
                source.put("title", documentTitle(doc));
                source.put("content", safe(chunk.getContent()));
                source.put("subjectCode", subjectCode(doc.getSubject()));
                source.put("subjectName", subjectName(doc.getSubject()));
                source.put("docType", safe(doc.getDocType()));
                source.put("resultType", resultType);
                source.put("knowledgePointIds", new ArrayList<>(chunkKpIds));
                source.put("knowledgePointNames", chunkKpIds.stream().map(kpNames::get)
                        .filter(Objects::nonNull).toList());
                source.put("pageNo", chunk.getPageNo());
                source.put("chapter", safe(chunk.getChapter()));
                source.put("publishStatus", KnowledgeConstants.PUBLISH_PUBLISHED);
                source.put("updatedAt", iso(doc.getUpdateTime() == null
                        ? doc.getCreateTime() : doc.getUpdateTime()));
                result.add(new IndexDoc(materialId(doc.getId(), chunk.getId()), source));
            }
        }
        return result;
    }

    public IndexDoc questionDoc(Question question) {
        if (question == null
                || !KnowledgeConstants.REVIEW_APPROVED.equals(question.getReviewStatus())
                || !KnowledgeConstants.PUBLISH_PUBLISHED.equals(question.getPublishStatus())) {
            return null;
        }
        List<Long> kpIds = questionKpMapper.selectList(Wrappers.<QuestionKnowledgePoint>lambdaQuery()
                        .eq(QuestionKnowledgePoint::getQuestionId, question.getId())
                        .eq(QuestionKnowledgePoint::getRelationType, KnowledgeConstants.RELATION_PRIMARY))
                .stream().map(QuestionKnowledgePoint::getKnowledgePointId).distinct().toList();
        if (kpIds.isEmpty()) {
            // 契约：没有 PRIMARY 知识点的题目不能进入推荐/搜索
            return null;
        }
        Map<Long, String> names = loadKpNames(new LinkedHashSet<>(kpIds));
        Map<String, Object> source = new java.util.LinkedHashMap<>();
        source.put("id", questionId(question.getId()));
        source.put("questionId", question.getId());
        source.put("questionCode", safe(question.getQuestionCode()));
        source.put("stem", safe(question.getStem()));
        source.put("subjectCode", subjectCode(question.getSubject()));
        source.put("subjectName", subjectName(question.getSubject()));
        source.put("type", safe(question.getType()));
        source.put("difficulty", safe(question.getDifficulty()));
        source.put("difficultyRank", difficultyRank(question.getDifficulty()));
        source.put("knowledgePointIds", new ArrayList<>(kpIds));
        source.put("knowledgePointNames", kpIds.stream().map(names::get)
                .filter(Objects::nonNull).toList());
        source.put("reviewStatus", KnowledgeConstants.REVIEW_APPROVED);
        source.put("publishStatus", KnowledgeConstants.PUBLISH_PUBLISHED);
        source.put("resultType", SearchConstants.RESULT_QUESTION);
        source.put("updatedAt", iso(question.getUpdateTime() == null
                ? question.getCreateTime() : question.getUpdateTime()));
        return new IndexDoc(questionId(question.getId()), source);
    }

    public List<Question> publishedQuestions(Long questionId) {
        return questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(questionId != null, Question::getId, questionId)
                .eq(Question::getReviewStatus, KnowledgeConstants.REVIEW_APPROVED)
                .eq(Question::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED)
                .orderByAsc(Question::getId));
    }

    public Question findQuestion(Long questionId) {
        return questionId == null ? null : questionMapper.selectById(questionId);
    }

    public List<KbDocument> publishedDocuments(Long kbId, Long docId) {
        return documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                .eq(kbId != null, KbDocument::getKbId, kbId)
                .eq(docId != null, KbDocument::getId, docId)
                .eq(KbDocument::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED)
                .orderByAsc(KbDocument::getId));
    }

    public static String documentTitle(KbDocument doc) {
        if (doc == null) {
            return "";
        }
        if (doc.getSourceName() != null && !doc.getSourceName().isBlank()) {
            return doc.getSourceName().trim();
        }
        String filename = safe(doc.getOriginalFilename());
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    public static String materialId(Long docId, Long chunkId) {
        return "material-" + docId + "-" + chunkId;
    }

    public static String questionId(Long questionId) {
        return "question-" + questionId;
    }

    private Map<Long, List<Long>> loadDocKpIds(List<KbDocument> docs) {
        Set<Long> docIds = docs.stream().map(KbDocument::getId).collect(Collectors.toSet());
        List<KbDocumentKnowledgePoint> relations = docKpMapper.selectList(
                Wrappers.<KbDocumentKnowledgePoint>lambdaQuery()
                        .in(KbDocumentKnowledgePoint::getDocumentId, docIds));
        return relations.stream().collect(Collectors.groupingBy(
                KbDocumentKnowledgePoint::getDocumentId,
                Collectors.mapping(KbDocumentKnowledgePoint::getKnowledgePointId,
                        Collectors.toList())));
    }

    private Map<Long, String> loadKpNames(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        return knowledgePointMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                        .in(KnowledgePoint::getId, ids))
                .stream().collect(Collectors.toMap(KnowledgePoint::getId, KnowledgePoint::getName));
    }

    private static String subjectName(String subject) {
        if (KnowledgeConstants.SUBJECT_MATH1.equals(subject) || SearchConstants.SUBJECT_MATH1.equals(subject)) {
            return "数学一";
        }
        return subject == null ? "" : subject;
    }

    private static String subjectCode(String subject) {
        if (KnowledgeConstants.SUBJECT_MATH1.equals(subject) || SearchConstants.SUBJECT_MATH1.equals(subject)) {
            return SearchConstants.SUBJECT_MATH1;
        }
        return subject == null ? "" : subject;
    }

    private static int difficultyRank(String difficulty) {
        if (difficulty == null) {
            return 3;
        }
        return switch (difficulty.toUpperCase()) {
            case "EASY" -> 1;
            case "MEDIUM" -> 2;
            default -> 3;
        };
    }

    private static String iso(LocalDateTime time) {
        if (time == null) {
            return null;
        }
        return time.atZone(ZoneId.systemDefault()).toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
