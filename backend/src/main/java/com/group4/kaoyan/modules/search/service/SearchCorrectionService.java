package com.group4.kaoyan.modules.search.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// [精读] 所属任务：全文检索（中文错字纠正）。
// [精读] 文件定位：搜索前/联想前调 correct(keyword, subjectCode)；词表来自 ES 聚合（知识点名 500 条 + 资料标题 300 条），内存缓存 5 分钟；只处理长度 3~20 的词。
// [精读] 算法要点：按与关键词等长窗口做字符级编辑距离（只允许替换/相邻换位，不做增删），避免半截输入被误纠；原词已在词表中或支持度不高于原词时不纠正；无把握返回 null，调用方不得自猜。
// [精读] 答辩边界：ES completion 的 fuzzy 按 UTF-8 字节算编辑距离，一个汉字 3 字节，替换一次就超过 fuzziness 上限，所以中文纠错必须自己算。
// [精读] 易混：这是“轻量纠错”，不是完整中文拼写检查；只作为建议（响应 suggestion/autoCorrected），用户仍可用原词重搜。
/**
 * 中文错字纠正：受控词表 + 字符级编辑距离。
 *
 * <p>为什么不直接用 ES completion 的 fuzzy：completion suggester 的 fuzzy 是在
 * UTF-8 <b>字节</b>上算编辑距离，而一个汉字占 3 个字节，一次“中直 → 中值”的替换
 * 就是 3 次编辑，超过 fuzziness 上限（最大 2），实测 ES 8.15.3 对中文一条都召回不了
 * （“测试一”能召回“测试丁”只是因为两个字只差最后一个字节）。所以中文错字必须自己算，
 * 不能再指望 completion fuzzy。</p>
 *
 * <p>做法：从 ES 聚合出知识点名与资料标题作为受控词表，按“与关键词等长的窗口”做
 * 一次编辑距离匹配（替换或相邻换位），命中窗口就是纠正词。只做等长替换而不是增删，
 * 避免把“全概率”这种正常的半截输入硬掰成“全概率公”。</p>
 *
 * <p>置信度：原词如果在词表里已经出现（哪怕只是一部分），说明用户输入的是真实词条，
 * 不纠正；只有纠正词的文档支持度严格高于原词时才给出建议。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchCorrectionService {

    /** 词表缓存时间：索引重建后最多 5 分钟自动生效，避免每次搜索都打一次聚合。 */
    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;

    private static final int MIN_KEYWORD_LENGTH = 3;
    private static final int MAX_KEYWORD_LENGTH = 20;
    private static final int KP_TERM_LIMIT = 500;
    private static final int TITLE_TERM_LIMIT = 300;

    private final ElasticsearchSearchClient client;
    private final SearchProperties properties;

    private final Map<String, Vocabulary> cache = new ConcurrentHashMap<>();

    /** 词表条目：文本 + 来源（知识点名优先）+ 支持该词条的文档数。 */
    record Term(String text, boolean knowledgePoint, long docCount) {
    }

    private record Vocabulary(long loadedAt, List<Term> terms) {
    }

    /**
     * 返回纠正后的关键词；没有把握时返回 {@code null}，调用方不得自行猜测。
     *
     * @param subjectCode 已归一的科目，ALL 表示不限
     */
    public String correct(String keyword, String subjectCode) {
        if (keyword == null) {
            return null;
        }
        String query = keyword.trim();
        if (query.length() < MIN_KEYWORD_LENGTH || query.length() > MAX_KEYWORD_LENGTH) {
            return null;
        }
        List<Term> terms = vocabulary(subjectCode);
        if (terms.isEmpty()) {
            return null;
        }
        String correction = pick(query, terms);
        return correction == null || correction.equals(query) ? null : correction;
    }

    private List<Term> vocabulary(String subjectCode) {
        String key = subjectCode == null ? SearchConstants.SUBJECT_ALL : subjectCode;
        Vocabulary cached = cache.get(key);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.loadedAt() < CACHE_TTL_MS) {
            return cached.terms();
        }
        List<Term> terms = loadVocabulary(key);
        cache.put(key, new Vocabulary(now, terms));
        return terms;
    }

    private List<Term> loadVocabulary(String subjectCode) {
        if (!client.isEnabled()) {
            return List.of();
        }
        Map<String, Term> merged = new LinkedHashMap<>();
        // 资料索引：知识点名 + 标题；题目索引只有知识点名（题干不进词表，避免泄露题目）
        collect(properties.getMaterialAlias(), subjectCode, true, merged);
        collect(properties.getQuestionAlias(), subjectCode, false, merged);
        return new ArrayList<>(merged.values());
    }

    private void collect(String alias, String subjectCode, boolean withTitle, Map<String, Term> merged) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("size", 0);
            body.put("track_total_hits", false);
            List<Object> filters = new ArrayList<>();
            filters.add(Map.of("term", Map.of("publishStatus", SearchConstants.PUBLISHED)));
            if (!SearchConstants.SUBJECT_ALL.equals(subjectCode)) {
                filters.add(Map.of("term", Map.of("subjectCode", subjectCode)));
            }
            body.put("query", Map.of("bool", Map.of("filter", filters)));

            Map<String, Object> aggs = new LinkedHashMap<>();
            aggs.put("kp", Map.of("terms", Map.of("field", "knowledgePointNames.keyword",
                    "size", KP_TERM_LIMIT)));
            if (withTitle) {
                aggs.put("title", Map.of("terms", Map.of("field", "title.keyword",
                        "size", TITLE_TERM_LIMIT)));
            }
            body.put("aggs", aggs);

            JsonNode response = client.search(alias, body);
            addBuckets(response.path("aggregations").path("kp").path("buckets"), true, merged);
            if (withTitle) {
                addBuckets(response.path("aggregations").path("title").path("buckets"), false, merged);
            }
        } catch (Exception e) {
            // 索引未建好 / 别名缺失时纠错直接不可用，不能把搜索打成 503
            log.debug("纠错词表加载失败 alias={}：{}", alias, e.getMessage());
        }
    }

    private static void addBuckets(JsonNode buckets, boolean knowledgePoint, Map<String, Term> merged) {
        if (!buckets.isArray()) {
            return;
        }
        for (JsonNode bucket : buckets) {
            String text = bucket.path("key").asText("");
            long count = bucket.path("doc_count").asLong(0);
            if (text.isBlank() || count <= 0) {
                continue;
            }
            Term old = merged.get(text);
            if (old == null) {
                merged.put(text, new Term(text, knowledgePoint, count));
            } else {
                // 同一个词既是知识点又是标题时，支持度相加、保留知识点来源
                merged.put(text, new Term(text, old.knowledgePoint() || knowledgePoint,
                        old.docCount() + count));
            }
        }
    }

    /**
     * 纯函数：从词表里挑出与原词等长、编辑距离为 1 的窗口。
     * 单独抽出来是为了能不看 ES 直接单测。
     */
    static String pick(String keyword, List<Term> terms) {
        if (keyword == null || keyword.length() < MIN_KEYWORD_LENGTH) {
            return null;
        }
        long literalSupport = 0;
        for (Term term : terms) {
            if (term.text().contains(keyword)) {
                literalSupport = Math.max(literalSupport, term.docCount());
            }
        }

        Term bestTerm = null;
        String bestWindow = null;
        for (Term term : terms) {
            String text = term.text();
            if (text.length() < keyword.length() || text.contains(keyword)) {
                // 词条本身包含原词，说明原词是真实存在的词条，不是错字
                continue;
            }
            for (int start = 0; start + keyword.length() <= text.length(); start++) {
                String window = text.substring(start, start + keyword.length());
                if (!isSingleEdit(window, keyword)) {
                    continue;
                }
                if (better(term, window, bestTerm, bestWindow)) {
                    bestTerm = term;
                    bestWindow = window;
                }
            }
        }
        if (bestTerm == null || bestTerm.docCount() < 1) {
            return null;
        }
        // 原词在词表里更常见时（哪怕只是一部分），说明用户输的是真词条，不纠正
        if (bestTerm.docCount() <= literalSupport) {
            return null;
        }
        return bestWindow;
    }

    private static boolean better(Term term, String window, Term bestTerm, String bestWindow) {
        if (bestTerm == null) {
            return true;
        }
        if (term.docCount() != bestTerm.docCount()) {
            return term.docCount() > bestTerm.docCount();
        }
        if (term.knowledgePoint() != bestTerm.knowledgePoint()) {
            return term.knowledgePoint();
        }
        // 完全并列时按字典序取，保证同样的输入永远给同样的建议
        return window.compareTo(bestWindow) < 0;
    }

    /** 等长字符串：一次替换或一次相邻换位算 1。 */
    static boolean isSingleEdit(String window, String keyword) {
        if (window.length() != keyword.length()) {
            return false;
        }
        int first = -1;
        int diffs = 0;
        for (int i = 0; i < window.length(); i++) {
            if (window.charAt(i) != keyword.charAt(i)) {
                diffs++;
                if (first < 0) {
                    first = i;
                }
                if (diffs > 2) {
                    return false;
                }
            }
        }
        if (diffs == 1) {
            return true;
        }
        return diffs == 2 && first + 1 < window.length()
                && window.charAt(first) == keyword.charAt(first + 1)
                && window.charAt(first + 1) == keyword.charAt(first);
    }
}