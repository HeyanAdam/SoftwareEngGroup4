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

// [精读] 所属任务：全文检索（后端检索引擎核心）。
// [精读] 文件定位：SearchService.search 是搜索页的主入口；buildSearchBody 组装 ES bool 查询；executeSearch 查 ES 并多取 1 条判断 hasMore；encodeCursor/decodeCursor 编解码 search_after 游标；spellSuggestion 是纠错兜底。
// [精读] 检索流程：参数归一化（type/subjectCode/sort/size，keyword 最长 100）→ 选索引（资料/题目/两个都查）→ 校验别名已初始化（没有就抛 SearchUnavailableException）→ 纠错（受控词表命中换词；原词零结果时再用 ES term suggester 重查一次）→ executeSearch 构造 bool 查询 → 记录搜索历史（失败不影响搜索返回）。
// [精读] 查询结构：filter 固定 publishStatus=PUBLISHED，可选 subjectCode/knowledgePointIds；should 里资料分支 = multi_match（title^3、knowledgePointNames^2、content）+ 标题 match_phrase 加权，题目分支 = 题干 multi_match（stem^3）+ 短语加权；minimum_should_match=1。
// [精读] 分页与高亮：size 取 pageSize+1 判定 hasMore；排序值三元组放进 search_after，游标 = Base64(JSON 排序值)，只由服务端下发、前端原样回传；高亮 <em> 由 ES 生成，资料知识点高亮按数组逐项对齐。
// [精读] 易混：结果按每 500 字/每段切片粒度存储；type=LECTURE/KNOWLEDGE_CARD 只看资料索引，QUESTION 只看题目索引，ALL 查两个索引；按科目浏览时允许 q 为空。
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
    private final SearchCorrectionService correctionService;

    public SearchResponse search(Long userId, String q, String type, String subjectCode,
                                 Long knowledgePointId, String sort, String cursor, Integer size) {
        return search(userId, q, type, subjectCode, knowledgePointId, sort, cursor, size, true);
    }

    // [精读] 这是搜索主流程：先归一化参数并校验 ES 可用/别名存在，再纠错换词，再执行查询；最后无论纠错与否都记录历史（SearchHistoryService 内部吞异常）。
    public SearchResponse search(Long userId, String q, String type, String subjectCode,
                                 Long knowledgePointId, String sort, String cursor, Integer size,
                                 boolean autoCorrect) {
        String normalizedType = normalizeEnum(type, SearchConstants.TYPES, SearchConstants.TYPE_ALL, "type");
        String normalizedSubject = normalizeEnum(subjectCode, SearchConstants.SUBJECTS,
                SearchConstants.SUBJECT_ALL, "subjectCode");
        // 按科目浏览：没有关键词但指定了科目时退化为 match_all + filter，不再强制要求 q。
        String keyword = normalizeKeyword(q, !SearchConstants.SUBJECT_ALL.equals(normalizedSubject));
        String normalizedSort = normalizeSort(sort);
        int pageSize = normalizeSize(size);

        client.requireEnabled();
        List<String> indices = indicesFor(normalizedType);
        ensureAliasesReady(indices);

        List<Object> searchAfter = decodeCursor(cursor);
        String effectiveKeyword = keyword;
        String suggestion = null;
        boolean autoCorrected = false;
        // [精读] 纠错触发点 1：受控词表（SearchCorrectionService）命中才换词；换词后 effectiveKeyword 改变，响应里带 suggestion 与 autoCorrected=true。
        if (autoCorrect && !keyword.isBlank()) {
            String corrected = correctionService.correct(keyword, normalizedSubject);
            if (StringUtils.hasText(corrected) && !corrected.equals(keyword)) {
                effectiveKeyword = corrected;
                suggestion = corrected;
                autoCorrected = true;
            }
        }
        SearchOutcome outcome = executeSearch(indices, effectiveKeyword, normalizedType,
                normalizedSubject, knowledgePointId, normalizedSort, searchAfter, pageSize);

        // 受控词表未命中且原词零结果时，term suggester 给出的纠错词也自动重查一次。
        if (autoCorrect && searchAfter == null && !keyword.isBlank()
                && !autoCorrected && outcome.items().isEmpty()) {
            String fallback = spellSuggestion(keyword, normalizedType);
            if (StringUtils.hasText(fallback) && !fallback.equals(keyword)) {
                effectiveKeyword = fallback;
                suggestion = fallback;
                autoCorrected = true;
                outcome = executeSearch(indices, effectiveKeyword, normalizedType,
                        normalizedSubject, knowledgePointId, normalizedSort, searchAfter, pageSize);
            }
        }

        if (!keyword.isBlank()) {
            historyService.recordSafely(userId, keyword, normalizedSubject, outcome.items().size());
        }
        return new SearchResponse(outcome.items(), outcome.nextCursor(), outcome.hasMore(),
                suggestion, effectiveKeyword, autoCorrected);
    }

    // [精读] 取 pageSize+1 条：多出的第 1 条只用来判断 hasMore，不返回；游标取当前页最后一条的 sort 值（非重复字段三元组），保证下一页从它之后继续。
    private SearchOutcome executeSearch(List<String> indices, String keyword, String type,
                                        String subjectCode, Long knowledgePointId, String sort,
                                        List<Object> searchAfter, int pageSize) {
        Map<String, Object> body = buildSearchBody(keyword, type, subjectCode, knowledgePointId,
                sort, searchAfter, pageSize + 1);
        JsonNode response = client.search(String.join(",", indices), body);
        JsonNode hits = response.path("hits").path("hits");

        List<ParsedHit> parsed = new ArrayList<>();
        for (JsonNode hit : hits) {
            parsed.add(parseHit(hit, keyword));
        }
        boolean hasMore = parsed.size() > pageSize;
        if (hasMore) {
            parsed = new ArrayList<>(parsed.subList(0, pageSize));
        }
        String nextCursor = hasMore && !parsed.isEmpty()
                ? encodeCursor(parsed.get(parsed.size() - 1).sort()) : null;
        return new SearchOutcome(parsed.stream().map(ParsedHit::item).toList(),
                nextCursor, hasMore);
    }

    // [精读] 查询体组装：track_total_hits=false（不统计总数，省性能）；highlight 允许跨字段匹配（require_field_match=false）；sort 固定带 _id 兜底保证游标唯一。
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
        if (!should.isEmpty()) {
            bool.put("should", should);
            bool.put("minimum_should_match", 1);
        }

        Map<String, Object> highlightFields = new LinkedHashMap<>();
        highlightFields.put("title", Map.of("fragment_size", 0, "number_of_fragments", 0));
        highlightFields.put("stem", Map.of("fragment_size", 0, "number_of_fragments", 0));
        highlightFields.put("content", Map.of(
                "fragment_size", 160,
                "number_of_fragments", properties.getMaxSnippetFragments()));
        highlightFields.put("knowledgePointNames", Map.of(
                "fragment_size", 0, "number_of_fragments", 0));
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
        List<Object> filter = new ArrayList<>();
        filter.add(Map.of("exists", Map.of("field", "chunkId")));
        if (!SearchConstants.TYPE_ALL.equals(type)) {
            filter.add(Map.of("term", Map.of("resultType", type)));
        }
        Map<String, Object> bool = new LinkedHashMap<>();
        if (!keyword.isBlank()) {
            bool.put("must", List.of(
                    multiMatch(keyword, List.of("title^3", "knowledgePointNames^2", "content"))));
            List<Object> boost = new ArrayList<>();
            boost.add(Map.of("match_phrase", Map.of("title", Map.of("query", keyword, "boost", 5))));
            bool.put("should", boost);
        }
        bool.put("filter", filter);
        return Map.of("bool", bool);
    }

    /** 题目分支：multi_match 负责召回，题干完整短语只做额外加权。 */
    private Map<String, Object> questionBranch(String keyword) {
        List<Object> filter = List.of(
                Map.of("exists", Map.of("field", "questionId")),
                Map.of("term", Map.of("reviewStatus", SearchConstants.APPROVED)),
                Map.of("term", Map.of("publishStatus", SearchConstants.PUBLISHED)));
        Map<String, Object> bool = new LinkedHashMap<>();
        if (!keyword.isBlank()) {
            bool.put("must", List.of(multiMatch(keyword, List.of("stem^3", "knowledgePointNames^2"))));
            List<Object> boost = new ArrayList<>();
            boost.add(Map.of("match_phrase", Map.of("stem", Map.of("query", keyword, "boost", 5))));
            bool.put("should", boost);
        }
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

    private ParsedHit parseHit(JsonNode hit, String keyword) {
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
        } else {
            titleHighlight = normalizeHighlightPhrase(titleHighlight, rawTitle, keyword);
        }
        String snippet = buildSnippet(hit, source, question);
        List<String> kpNames = new ArrayList<>();
        source.path("knowledgePointNames").forEach(node -> kpNames.add(node.asText()));
        List<Long> kpIds = new ArrayList<>();
        source.path("knowledgePointIds").forEach(node -> kpIds.add(node.asLong()));
        List<String> kpHighlights = knowledgePointHighlights(hit, kpNames, keyword);

        // 验收口径：每条结果至少在标题、摘要或知识点中有一处 <em>；
        // ES 分词后可能一段都没命中（同义词/短语跨 token），这里用原词兜底。
        if (!containsEm(titleHighlight) && !containsEm(snippet) && !containsEm(kpHighlights)) {
            String highlightedTitle = emphasize(titleHighlight == null ? rawTitle : titleHighlight, keyword);
            if (containsEm(highlightedTitle)) {
                titleHighlight = highlightedTitle;
            } else {
                snippet = emphasize(snippet == null ? "" : snippet, keyword);
            }
        }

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
                source.has("difficulty") ? source.path("difficulty").asText(null) : null,
                kpIds,
                kpHighlights);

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

    private String normalizeKeyword(String q, boolean allowEmpty) {
        if (!StringUtils.hasText(q)) {
            if (allowEmpty) {
                return "";
            }
            throw new BizException(ErrorCode.PARAM_INVALID, "搜索关键词不能为空或先选择科目");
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

    // [精读] 游标 = Base64Url(JSON 数组[排序值1, 排序值2, 排序值3])；解码时校验必须是长度为 3 的数组，非法直接抛 400（前端会清游标重查第一页）。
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

    /** 知识点高亮按名称对齐：ES 返回的是数组片段，丢掉标签后与 knowledgePointNames 逐项匹配。 */
    private static List<String> knowledgePointHighlights(JsonNode hit, List<String> names,
                                                         String keyword) {
        List<String> fragments = new ArrayList<>();
        for (JsonNode node : hit.path("highlight").path("knowledgePointNames")) {
            fragments.add(node.asText());
        }
        List<String> result = new ArrayList<>();
        for (String name : names) {
            String matched = null;
            for (int i = 0; i < fragments.size(); i++) {
                if (name.equals(plain(fragments.get(i)))) {
                    matched = fragments.remove(i);
                    break;
                }
            }
            result.add(matched == null ? emphasize(name, keyword)
                    : normalizeHighlightPhrase(matched, name, keyword));
        }
        return result;
    }

    /**
     * 短语在原文中连续出现时合成一个 {@code <em>}，避免前端把“中值”“定理”画成两块。
     * 例如 ES 返回 {@code <em>中值</em><em>定理</em>}，最终展示为
     * {@code <em>中值定理</em>}。
     */
    private static String normalizeHighlightPhrase(String html, String rawText, String keyword) {
        String normalized = safeHighlight(html);
        if (normalized == null || keyword == null || keyword.isBlank() || rawText == null) {
            return normalized;
        }
        if (plain(normalized).contains(keyword)
                && !normalized.contains("<em>" + escape(keyword) + "</em>")) {
            return emphasize(rawText, keyword);
        }
        return normalized;
    }

    private static boolean containsEm(String value) {
        return value != null && value.contains("<em>");
    }

    private static boolean containsEm(List<String> values) {
        for (String value : values) {
            if (containsEm(value)) {
                return true;
            }
        }
        return false;
    }

    private static String plain(String html) {
        return html == null ? "" : html.replaceAll("<[^>]*>", "");
    }

    /** 原词兜底高亮：只标第一次出现，文本先转义，避免把业务数据当 HTML 渲染。 */
    static String emphasize(String text, String keyword) {
        if (text == null || text.isBlank()) {
            return text == null ? "" : text;
        }
        if (keyword == null || keyword.isBlank()) {
            return escape(text);
        }
        String lowerText = text.toLowerCase();
        String lowerKeyword = keyword.toLowerCase();
        int index = lowerText.indexOf(lowerKeyword);
        if (index < 0) {
            return escape(text);
        }
        int end = index + keyword.length();
        return escape(text.substring(0, index)) + "<em>" + escape(text.substring(index, end))
                + "</em>" + escape(text.substring(end));
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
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
                .replaceAll("<(?!em>|/em>)[^>]*>", "")
                .replace("</em><em>", "");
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

    private record SearchOutcome(List<SearchResponse.SearchItem> items, String nextCursor,
                                 boolean hasMore) {
    }
}
