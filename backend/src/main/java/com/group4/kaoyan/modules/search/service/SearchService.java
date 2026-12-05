package com.group4.kaoyan.modules.search.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.dto.SearchResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 学生搜索：BM25 + 字段权重 + 服务端高亮 + search_after 游标。
 *
 * <p>查询打到读写别名上，索引版本对调用方不可见；资料与题目放在两个索引里，
 * 但用一次 multi-index 查询加 should 分支合并，保证游标在两类结果之间也不重复。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchService {

    private final ElasticsearchSearchClient client;
    private final SearchProperties properties;
    private final ObjectMapper objectMapper;
    private final SearchHistoryService historyService;

    public SearchResponse search(Long userId, String q, String type, String subjectCode,
                                 Long knowledgePointId, String sort, String cursor, Integer size) {
        String keyword = normalizeKeyword(q);
        String normalizedType = normalizeEnum(type, SearchConstants.TYPES, SearchConstants.TYPE_ALL, "type");
        String normalizedSubject = normalizeEnum(subjectCode, SearchConstants.SUBJECTS,
                SearchConstants.SUBJECT_ALL, "subjectCode");
        String normalizedSort = normalizeSort(sort);
        int pageSize = normalizeSize(size);

        client.requireEnabled();
        List<String> indices = indicesFor(normalizedType);
        ensureAliasesReady(indices);

        List<Object> searchAfter = decodeCursor(cursor);
        Map<String, Object> body = buildSearchBody(keyword, normalizedType, normalizedSubject,
                knowledgePointId, normalizedSort, searchAfter, pageSize + 1);
        JsonNode response = client.search(String.join(",", indices), body);
        JsonNode hits = response.path("hits").path("hits");

        List<ParsedHit> parsed = new ArrayList<>();
        for (JsonNode hit : hits) {
            parsed.add(parseHit(hit));
        }
        boolean hasMore = parsed.size() > pageSize;
        if (hasMore) {
            parsed = new ArrayList<>(parsed.subList(0, pageSize));
        }
        String nextCursor = hasMore && !parsed.isEmpty()
                ? encodeCursor(parsed.get(parsed.size() - 1).sort()) : null;

        List<SearchResponse.SearchItem> items = parsed.stream().map(ParsedHit::item).toList();
        String suggestion = items.isEmpty() ? spellSuggestion(keyword, normalizedType) : null;
        historyService.recordSafely(userId, keyword, normalizedSubject, items.size());
        return new SearchResponse(items, nextCursor, hasMore, suggestion);
    }

    private Map<String, Object> buildSearchBody(String keyword, String type, String subjectCode,
                                                Long knowledgePointId, String sort,
                                                List<Object> searchAfter, int fetchSize) {
        List<Object> filters = new ArrayList<>();
        filters.add(Map.of("term", Map.of("publishStatus", SearchConstants.PUBLISHED)));
        if (!SearchConstants.SUBJECT_ALL.equals(subjectCode)) {
            filters.add(Map.of("term", Map.of("subjectCode", subjectCode)));
        }
        if (knowledgePointId != null) {
            filters.add(Map.of("term", Map.of("knowledgePointIds", knowledgePointId)));
        }

        List<Object> should = new ArrayList<>();
        if (!SearchConstants.TYPE_QUESTION.equals(type)) {
            should.add(materialBranch(keyword, type));
        }
        if (SearchConstants.TYPE_ALL.equals(type) || SearchConstants.TYPE_QUESTION.equals(type)) {
            should.add(questionBranch(keyword));
        }

        Map<String, Object> bool = new LinkedHashMap<>();
        bool.put("filter", filters);
        bool.put("should", should);
        bool.put("minimum_should_match", 1);

        Map<String, Object> highlightFields = new LinkedHashMap<>();
        highlightFields.put("title", Map.of("fragment_size", 0, "number_of_fragments", 0));
        highlightFields.put("stem", Map.of("fragment_size", 0, "number_of_fragments", 0));
        highlightFields.put("content", Map.of(
                "fragment_size", 160,
                "number_of_fragments", properties.getMaxSnippetFragments()));
        Map<String, Object> highlight = new LinkedHashMap<>();
        highlight.put("pre_tags", List.of("<em>"));
        highlight.put("post_tags", List.of("</em>"));
        highlight.put("require_field_match", false);
        highlight.put("fields", highlightFields);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("size", fetchSize);
        body.put("track_total_hits", false);
        body.put("query", Map.of("bool", bool));
        body.put("highlight", highlight);
        body.put("sort", sortSpec(sort));
        if (searchAfter != null) {
            body.put("search_after", searchAfter);
        }
        return body;
    }

    /** 资料分支：multi_match 负责召回，完整标题短语只做额外加权，不能当硬条件。 */
    private Map<String, Object> materialBranch(String keyword, String type) {
        List<Object> must = new ArrayList<>();
        must.add(multiMatch(keyword, List.of("title^3", "knowledgePointNames^2", "content")));
        List<Object> should = new ArrayList<>();
        should.add(Map.of("match_phrase", Map.of("title", Map.of("query", keyword, "boost", 5))));
        List<Object> filter = new ArrayList<>();
        filter.add(Map.of("exists", Map.of("field", "chunkId")));
        if (!SearchConstants.TYPE_ALL.equals(type)) {
            filter.add(Map.of("term", Map.of("resultType", type)));
        }
        Map<String, Object> bool = new LinkedHashMap<>();
        bool.put("must", must);
        bool.put("should", should);
        bool.put("filter", filter);
        return Map.of("bool", bool);
    }

    /** 题目分支：multi_match 负责召回，题干完整短语只做额外加权。 */
    private Map<String, Object> questionBranch(String keyword) {
        List<Object> must = new ArrayList<>();
        must.add(multiMatch(keyword, List.of("stem^3", "knowledgePointNames^2")));
        List<Object> should = new ArrayList<>();
        should.add(Map.of("match_phrase", Map.of("stem", Map.of("query", keyword, "boost", 5))));
        List<Object> filter = List.of(
                Map.of("exists", Map.of("field", "questionId")),
                Map.of("term", Map.of("reviewStatus", SearchConstants.APPROVED)),
                Map.of("term", Map.of("publishStatus", SearchConstants.PUBLISHED)));
        Map<String, Object> bool = new LinkedHashMap<>();
        bool.put("must", must);
        bool.put("should", should);
        bool.put("filter", filter);
        return Map.of("bool", bool);
    }

    private Map<String, Object> multiMatch(String keyword, List<String> fields) {
        Map<String, Object> multi = new LinkedHashMap<>();
        multi.put("query", keyword);
        multi.put("fields", fields);
        multi.put("type", "best_fields");
        multi.put("operator", "or");
        multi.put("minimum_should_match", "60%");
        multi.put("tie_breaker", 0.3);
        return Map.of("multi_match", multi);
    }

    private List<Object> sortSpec(String sort) {
        if (SearchConstants.SORT_UPDATED_AT.equals(sort)) {
            return List.of(
                    Map.of("updatedAt", Map.of("order", "desc", "unmapped_type", "date")),
                    Map.of("_score", Map.of("order", "desc")),
                    Map.of("id", Map.of("order", "asc", "unmapped_type", "keyword")));
        }
        if (SearchConstants.SORT_DIFFICULTY.equals(sort)) {
            return List.of(
                    Map.of("difficultyRank", Map.of("order", "asc", "missing", "_last",
                            "unmapped_type", "integer")),
                    Map.of("updatedAt", Map.of("order", "desc", "unmapped_type", "date")),
                    Map.of("id", Map.of("order", "asc", "unmapped_type", "keyword")));
        }
        return List.of(
                Map.of("_score", Map.of("order", "desc")),
                Map.of("updatedAt", Map.of("order", "desc", "unmapped_type", "date")),
                Map.of("id", Map.of("order", "asc", "unmapped_type", "keyword")));
    }

    private ParsedHit parseHit(JsonNode hit) {
        JsonNode source = hit.path("_source");
        String id = source.path("id").asText(null);
        if (id == null && source.has("questionId")) {
            id = SearchIndexDocumentFactory.questionId(source.path("questionId").asLong());
        }
        String resultType = source.path("resultType").asText(
                source.has("questionId") ? SearchConstants.RESULT_QUESTION : SearchConstants.RESULT_LECTURE);
        boolean question = SearchConstants.RESULT_QUESTION.equals(resultType);
        String rawTitle = question ? source.path("stem").asText("") : source.path("title").asText("");
        String titleHighlight = highlight(hit, question ? "stem" : "title");
        if (titleHighlight == null) {
            titleHighlight = rawTitle;
        }
        String snippet = buildSnippet(hit, source, question);
        List<String> kpNames = new ArrayList<>();
        source.path("knowledgePointNames").forEach(node -> kpNames.add(node.asText()));

        SearchResponse.SearchItem item = new SearchResponse.SearchItem(
                id,
                resultType,
                rawTitle,
                safeHighlight(titleHighlight),
                safeHighlight(snippet),
                source.path("subjectCode").asText(""),
                source.path("subjectName").asText(""),
                source.has("docId") ? source.path("docId").asLong() : null,
                source.has("chunkId") ? source.path("chunkId").asLong() : null,
                source.has("pageNo") && !source.path("pageNo").isNull()
                        ? source.path("pageNo").asInt() : null,
                kpNames,
                hit.path("_score").isNumber() ? hit.path("_score").asDouble() : null,
                formatUpdatedAt(source.path("updatedAt").asText(null)),
                source.has("questionId") ? source.path("questionId").asLong() : null,
                source.has("difficulty") ? source.path("difficulty").asText(null) : null);

        List<Object> sortValues = objectMapper.convertValue(hit.path("sort"),
                new TypeReference<List<Object>>() {
                });
        // 题目索引历史上没有 id 字段时，第三段排序值为 null；用文档主键补齐，保证游标可翻页。
        if (sortValues != null && sortValues.size() == 3 && sortValues.get(2) == null) {
            sortValues.set(2, item.id());
        }
        return new ParsedHit(item, sortValues);
    }

    private String buildSnippet(JsonNode hit, JsonNode source, boolean question) {
        List<String> fragments = new ArrayList<>();
        JsonNode highlighted = hit.path("highlight").path(question ? "stem" : "content");
        for (JsonNode node : highlighted) {
            fragments.add(node.asText());
        }
        if (fragments.isEmpty() && question) {
            String stem = source.path("stem").asText("");
            if (!stem.isBlank()) {
                fragments.add(truncate(stem, 160));
            }
        }
        if (fragments.isEmpty()) {
            String content = source.path("content").asText("");
            if (!content.isBlank()) {
                fragments.add(truncate(content, 160));
            }
        }
        if (fragments.size() > properties.getMaxSnippetFragments()) {
            fragments = new ArrayList<>(fragments.subList(0, properties.getMaxSnippetFragments()));
        }
        return String.join(" … ", fragments);
    }

    public String spellSuggestion(String keyword, String type) {
        if (keyword.length() < 2) {
            return null;
        }
        try {
            String field = SearchConstants.TYPE_QUESTION.equals(type) ? "stem" : "title";
            String index = SearchConstants.TYPE_QUESTION.equals(type)
                    ? properties.getQuestionAlias() : properties.getMaterialAlias();
            Map<String, Object> term = new LinkedHashMap<>();
            term.put("field", field);
            term.put("suggest_mode", "always");
            term.put("size", 1);
            Map<String, Object> body = Map.of("suggest", Map.of(
                    "spell", Map.of("text", keyword, "term", term)));
            JsonNode response = client.search(index, body);
            JsonNode options = response.path("suggest").path("spell").path(0).path("options");
            if (options.isArray() && !options.isEmpty()) {
                String candidate = options.get(0).path("text").asText("");
                if (!candidate.isBlank() && !candidate.equals(keyword)) {
                    return candidate;
                }
            }
        } catch (Exception e) {
            log.debug("拼写纠正失败，忽略 suggest：{}", e.getMessage());
        }
        return null;
    }

    private void ensureAliasesReady(List<String> indices) {
        for (String index : indices) {
            if (client.aliasIndices(index).isEmpty()) {
                throw new com.group4.kaoyan.modules.search.client.SearchUnavailableException(
                        "搜索索引尚未初始化，请先执行全量重建：" + index);
            }
        }
    }

    private List<String> indicesFor(String type) {
        if (SearchConstants.TYPE_QUESTION.equals(type)) {
            return List.of(properties.getQuestionAlias());
        }
        if (SearchConstants.TYPE_LECTURE.equals(type)
                || SearchConstants.TYPE_KNOWLEDGE_CARD.equals(type)) {
            return List.of(properties.getMaterialAlias());
        }
        return List.of(properties.getMaterialAlias(), properties.getQuestionAlias());
    }

    private String normalizeKeyword(String q) {
        if (!StringUtils.hasText(q)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "搜索关键词不能为空");
        }
        String trimmed = q.trim();
        if (trimmed.length() > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "搜索关键词不能超过 100 个字符");
        }
        return trimmed;
    }

    private static String normalizeEnum(String value, java.util.Set<String> allowed,
                                        String defaultValue, String field) {
        if (!StringUtils.hasText(value)) {
            return defaultValue;
        }
        String normalized = value.trim().toUpperCase();
        if (!allowed.contains(normalized)) {
            throw new BizException(ErrorCode.PARAM_INVALID, field + " 非法：" + value);
        }
        return normalized;
    }

    private static int normalizeSize(Integer size) {
        if (size == null) {
            return SearchConstants.DEFAULT_SIZE;
        }
        if (size < 1 || size > SearchConstants.MAX_SIZE) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "size 必须在 1 到 " + SearchConstants.MAX_SIZE + " 之间");
        }
        return size;
    }

    /** sort 是 camelCase，不能用通用大写枚举校验，否则 updatedAt 会变成 UPDATEDAT。 */
    private static String normalizeSort(String sort) {
        if (!StringUtils.hasText(sort)) {
            return SearchConstants.SORT_RELEVANCE;
        }
        return switch (sort.trim().toLowerCase()) {
            case "relevance" -> SearchConstants.SORT_RELEVANCE;
            case "updatedat" -> SearchConstants.SORT_UPDATED_AT;
            case "difficulty" -> SearchConstants.SORT_DIFFICULTY;
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "sort 非法：" + sort);
        };
    }

    private List<Object> decodeCursor(String cursor) {
        if (!StringUtils.hasText(cursor)) {
            return null;
        }
        try {
            String json = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            JsonNode node = objectMapper.readTree(json);
            if (!node.isArray() || node.size() != 3
                    || !(node.get(0).isNumber() || node.get(0).isTextual())) {
                throw new IllegalArgumentException("cursor 结构不正确");
            }
            return objectMapper.convertValue(node, new TypeReference<List<Object>>() {
            });
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "cursor 非法");
        }
    }

    private String encodeCursor(List<Object> sortValues) {
        try {
            String json = objectMapper.writeValueAsString(sortValues);
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(json.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "cursor 生成失败");
        }
    }

    private static String highlight(JsonNode hit, String field) {
        JsonNode values = hit.path("highlight").path(field);
        if (values.isArray() && !values.isEmpty()) {
            return values.get(0).asText();
        }
        return null;
    }

    /** 只保留 <em> 标签；script/style/iframe 连内容一起丢弃，其余标签剥壳保留文字。 */
    private static String safeHighlight(String value) {
        if (value == null) {
            return null;
        }
        return value
                .replaceAll("(?is)<(script|style|iframe|object|embed)[^>]*>.*?</\\1>", "")
                .replaceAll("<(?!em>|/em>)[^>]*>", "");
    }

    private static String formatUpdatedAt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            long epoch = Long.parseLong(value);
            return OffsetDateTime.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.systemDefault())
                    .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        } catch (NumberFormatException ignored) {
            return value;
        }
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private record ParsedHit(SearchResponse.SearchItem item, List<Object> sort) {
    }
}
