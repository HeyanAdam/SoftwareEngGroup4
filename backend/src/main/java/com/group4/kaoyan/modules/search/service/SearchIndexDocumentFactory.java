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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

// [精读] 所属任务：全文检索（MySQL 业务数据 → ES 文档转换）。
// [精读] 文件定位：索引的“数据来源边界”，只有通过这里校验的数据才会进 ES。
// [精读] 资料规则 materialDocs：只取 publishStatus=PUBLISHED 且 activeContentVersion>0 的文档，按 activeContentVersion 取 chunk 切片；每片生成一条文档（id=docId:chunkId），resultType 按 docType 分为 LECTURE / KNOWLEDGE_CARD；knowledgePointIds = 文档级知识点 ∪ 切片级知识点；suggest 字段供 completion 联想。
// [精读] 题目规则 questionDoc：必须 REVIEW_APPROVED + PUBLISHED 且有 PRIMARY 知识点，否则返回 null（消费方据此删除索引）；只写题干、难度、知识点，绝不写答案/解析。
// [精读] 易混：materialId/questionId 生成的 ES 文档 _id 与业务主键不同（资料是 文档id:切片id 组合字符串）；subject 取值映射为 MATH1/CS408。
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

    // [精读] 生成资料索引文档：每条切片一个 IndexDoc，id = docId:chunkId；chunk 只取当前 activeContentVersion 的，草稿/旧版本切片不会混入。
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
                source.put("suggest", materialSuggests(documentTitle(doc), doc.getId(),
                        subjectCode(doc.getSubject()), new ArrayList<>(chunkKpIds), kpNames));
                source.put("publishStatus", KnowledgeConstants.PUBLISH_PUBLISHED);
                source.put("updatedAt", iso(doc.getUpdateTime() == null
                        ? doc.getCreateTime() : doc.getUpdateTime()));
                result.add(new IndexDoc(materialId(doc.getId(), chunk.getId()), source));
            }
        }
        return result;
    }

    /** completion 字段的输入长度上限，与 mapping 的 max_input_length 保持一致。 */
    private static final int SUGGEST_INPUT_MAX = 100;
    private static final int SUGGEST_WEIGHT_KNOWLEDGE_POINT = 100;
    private static final int SUGGEST_WEIGHT_TITLE = 60;

    /**
     * 资料联想：知识点名（权重 100）优先于资料标题（权重 60）。
     * completion 只支持 input/weight/contexts，定位信息靠 _source 里的 title 与知识点字段对齐；
     * contexts 带科目，联想可以直接在 ES 侧按科目过滤。
     */
    private static List<Map<String, Object>> materialSuggests(String title, Long docId,
                                                              String subjectCode,
                                                              List<Long> kpIds,
                                                              Map<Long, String> kpNames) {
        List<Map<String, Object>> suggests = knowledgePointSuggests(kpIds, kpNames, subjectCode);
        String input = truncateForSuggest(title);
        if (!input.isBlank()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("input", List.of(input));
            entry.put("weight", SUGGEST_WEIGHT_TITLE);
            entry.put("contexts", Map.of("subject", List.of(subjectCode)));
            suggests.add(entry);
        }
        return suggests;
    }

    /** 题目只贡献知识点联想，题干不进 completion：题干过长，且联想不该泄露题目内容。 */
    private static List<Map<String, Object>> knowledgePointSuggests(List<Long> kpIds,
                                                                    Map<Long, String> kpNames,
                                                                    String subjectCode) {
        List<Map<String, Object>> suggests = new ArrayList<>();
        if (kpIds == null) {
            return suggests;
        }
        for (Long kpId : new LinkedHashSet<>(kpIds)) {
            String name = kpNames == null ? null : kpNames.get(kpId);
            String input = truncateForSuggest(name);
            if (input.isBlank()) {
                continue;
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("input", List.of(input));
            entry.put("weight", SUGGEST_WEIGHT_KNOWLEDGE_POINT);
            entry.put("contexts", Map.of("subject", List.of(subjectCode)));
            suggests.add(entry);
        }
        return suggests;
    }

    private static String truncateForSuggest(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() <= SUGGEST_INPUT_MAX
                ? trimmed : trimmed.substring(0, SUGGEST_INPUT_MAX);
    }

    // [精读] 生成题目索引文档：三道门槛都要过（已审核、已发布、有 PRIMARY 知识点），任一不满足返回 null，调用方按“删除该题索引”处理。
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
        source.put("suggest", knowledgePointSuggests(kpIds, names,
                subjectCode(question.getSubject())));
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
        String code = SearchConstants.toSubjectCode(subject);
        if (SearchConstants.SUBJECT_MATH1.equals(code)) {
            return "数学一";
        }
        if (SearchConstants.SUBJECT_CS408.equals(code)) {
            return "计算机 408";
        }
        return subject == null ? "" : subject;
    }

    private static String subjectCode(String subject) {
        return SearchConstants.toSubjectCode(subject);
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
