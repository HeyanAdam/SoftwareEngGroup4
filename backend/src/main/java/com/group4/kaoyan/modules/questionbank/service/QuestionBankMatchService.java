package com.group4.kaoyan.modules.questionbank.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.entity.QuestionKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.questionbank.dto.QuestionBankMatch;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 题库精确匹配：给一段题干文本，找出人工资库中<b>已审核、已发布</b>的同款题目。
 *
 * <p>这是「先查题库、命中用人工核验的内容、未命中再调 AI」里的第一跳。
 * 命中条件与推荐候选保持一致：{@code review_status = APPROVED}
 * 且 {@code publish_status = PUBLISHED}，因此返回的答案、解析一定是人工复核过的版本。</p>
 *
 * <p>性能口径：题库规模在千级以内，每次从库里拉一页候选到内存打分，并做
 * {@code cache-seconds} 秒快照缓存；后台改题后最迟一个缓存周期生效，
 * 也可由管理端调用 {@link #invalidate()} 立即失效。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuestionBankMatchService {

    /** 命中题库时写入 meta/done 的 model 字段，前端据此显示「题库」而不是模型名。 */
    public static final String MODEL = "question-bank";

    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final AiProperties props;
    private final ObjectMapper objectMapper;

    private volatile Snapshot snapshot;

    /** 是否开启题库匹配（关掉后全部问题都走大模型）。 */
    public boolean enabled() {
        return props.getQuestionBank().isEnabled();
    }

    /**
     * 匹配最相似的一道题。
     *
     * @param questionText 学生题目原文（OCR 结果或用户确认过的题干）
     * @return 命中返回题目快照；未命中、未开启、题干太短都返回 {@code Optional.empty()}
     */
    public Optional<QuestionBankMatch> match(String questionText) {
        if (!enabled()) {
            return Optional.empty();
        }
        List<QuestionBankMatch> hits = search(questionText, 1);
        return hits.isEmpty() ? Optional.empty() : Optional.of(hits.get(0));
    }

    /**
     * 按相似度返回前 topK 条命中，供调试接口与人工排查用。
     */
    public List<QuestionBankMatch> search(String questionText, int topK) {
        String normalized = QuestionBankMatcher.normalize(questionText);
        if (!QuestionBankMatcher.isMatchable(normalized)) {
            return List.of();
        }
        Set<String> queryShingles = QuestionBankMatcher.shingles(normalized);
        double threshold = props.getQuestionBank().getMatchThreshold();

        List<Candidate> candidates = candidates();
        List<Candidate> scored = new ArrayList<>();
        for (Candidate candidate : candidates) {
            // 题干单独比一次、题干+选项再比一次，取高分：
            // 学生可能只拍题干，也可能把选项一起拍进来
            double score = Math.max(
                    QuestionBankMatcher.score(normalized, queryShingles,
                            candidate.stemNormalized(), candidate.stemShingles()),
                    QuestionBankMatcher.score(normalized, queryShingles,
                            candidate.fullNormalized(), candidate.fullShingles()));
            if (score >= threshold) {
                scored.add(candidate.withScore(score));
            }
        }
        if (scored.isEmpty()) {
            log.debug("题库未命中：题干长度={} 候选数={}", normalized.length(), candidates.size());
            return List.of();
        }
        scored.sort(Comparator.comparingDouble(Candidate::score).reversed());
        int limit = Math.max(1, Math.min(topK, 20));
        List<Candidate> top = scored.size() > limit ? scored.subList(0, limit) : scored;
        Map<Long, KpLinks> links = linksOf(top.stream().map(c -> c.question().getId()).toList());
        List<QuestionBankMatch> result = new ArrayList<>(top.size());
        for (Candidate candidate : top) {
            result.add(toMatch(candidate, links.getOrDefault(candidate.question().getId(), KpLinks.EMPTY)));
        }
        log.info("题库命中 {} 条：topScore={} code={}", result.size(),
                String.format("%.3f", result.get(0).score()), result.get(0).questionCode());
        return result;
    }

    /** 题库内容变更后立即失效快照；管理端审核/发布/删除时调用。 */
    public void invalidate() {
        snapshot = null;
    }

    // ---------- 候选快照 ----------

    private List<Candidate> candidates() {
        AiProperties.QuestionBank cfg = props.getQuestionBank();
        long ttlMillis = Math.max(0, cfg.getCacheSeconds()) * 1000L;
        Snapshot current = snapshot;
        if (current != null && (ttlMillis == 0
                || System.currentTimeMillis() - current.loadedAt() < ttlMillis)) {
            return current.candidates();
        }
        synchronized (this) {
            current = snapshot;
            if (current != null && (ttlMillis == 0
                    || System.currentTimeMillis() - current.loadedAt() < ttlMillis)) {
                return current.candidates();
            }
            Snapshot loaded = load();
            snapshot = loaded;
            return loaded.candidates();
        }
    }

    private Snapshot load() {
        int max = Math.max(1, props.getQuestionBank().getMaxCandidates());
        // 用字符串列名而不是 lambda：本类会被纯单测直接 new 出来跑，
        // 没有 Spring 上下文时 lambda 缓存尚未初始化，会抛 MybatisPlusException。
        QueryWrapper<Question> wrapper = new QueryWrapper<>();
        wrapper.select("id", "question_code", "subject", "type", "difficulty", "stem",
                        "options_json", "answer", "explanation", "source_name")
                .eq("review_status", KnowledgeConstants.REVIEW_APPROVED)
                .eq("publish_status", KnowledgeConstants.PUBLISH_PUBLISHED)
                .orderByDesc("id")
                .last("LIMIT " + max);
        List<Question> questions = questionMapper.selectList(wrapper);
        List<Candidate> candidates = new ArrayList<>(questions.size());
        for (Question question : questions) {
            String stemNormalized = QuestionBankMatcher.normalize(question.getStem());
            String fullNormalized = QuestionBankMatcher.normalize(textForMatch(question));
            if (fullNormalized.isEmpty()) {
                continue;
            }
            candidates.add(new Candidate(question,
                    stemNormalized, QuestionBankMatcher.shingles(stemNormalized),
                    fullNormalized, QuestionBankMatcher.shingles(fullNormalized), 0d));
        }
        log.info("题库匹配快照已加载：{} 道已发布题目", candidates.size());
        return new Snapshot(candidates, System.currentTimeMillis());
    }

    /** 参与比对的是「题干 + 选项」：学生拍照时常把选项一起拍进去，选项能显著提高区分度。 */
    private String textForMatch(Question question) {
        StringBuilder sb = new StringBuilder();
        if (question.getStem() != null) {
            sb.append(question.getStem());
        }
        options(question.getOptionsJson()).values().forEach(sb::append);
        return sb.toString();
    }

    // ---------- 组装 ----------

    private QuestionBankMatch toMatch(Candidate candidate, KpLinks links) {
        Question q = candidate.question();
        return new QuestionBankMatch(
                q.getId(),
                q.getQuestionCode(),
                q.getSubject(),
                q.getType(),
                q.getDifficulty(),
                q.getStem(),
                options(q.getOptionsJson()),
                q.getAnswer(),
                q.getExplanation(),
                q.getSourceName(),
                links.ids(),
                links.codes(),
                candidate.score());
    }

    private Map<String, String> options(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return Map.of();
        }
        try {
            JsonNode node = objectMapper.readTree(optionsJson);
            Map<String, String> options = new LinkedHashMap<>();
            if (node.isObject()) {
                node.fields().forEachRemaining(entry ->
                        options.put(entry.getKey(), entry.getValue().asText("")));
            } else if (node.isArray()) {
                // 兼容 [{key:"A", text:"..."}] 形态
                for (JsonNode item : node) {
                    String key = item.path("key").asText(null);
                    String text = item.path("text").asText("");
                    if (key != null && !key.isBlank()) {
                        options.put(key, text);
                    }
                }
            }
            return options;
        } catch (Exception e) {
            log.warn("选项解析失败，按无选项处理：{}", e.getMessage());
            return Map.of();
        }
    }

    private Map<Long, KpLinks> linksOf(List<Long> questionIds) {
        if (questionIds == null || questionIds.isEmpty()) {
            return Map.of();
        }
        QueryWrapper<QuestionKnowledgePoint> wrapper = new QueryWrapper<>();
        wrapper.in("question_id", questionIds);
        List<QuestionKnowledgePoint> relations = questionKpMapper.selectList(wrapper);
        if (relations.isEmpty()) {
            return Map.of();
        }
        Set<Long> kpIds = new LinkedHashSet<>();
        relations.forEach(r -> kpIds.add(r.getKnowledgePointId()));
        Map<Long, String> codeById = new HashMap<>();
        for (KnowledgePoint kp : knowledgePointMapper.selectBatchIds(kpIds)) {
            codeById.put(kp.getId(), kp.getCode());
        }
        Map<Long, List<QuestionKnowledgePoint>> byQuestion = new HashMap<>();
        relations.forEach(r -> byQuestion.computeIfAbsent(r.getQuestionId(), k -> new ArrayList<>()).add(r));
        Map<Long, KpLinks> result = new HashMap<>();
        byQuestion.forEach((questionId, list) -> {
            List<Long> ids = new ArrayList<>();
            List<String> codes = new ArrayList<>();
            for (QuestionKnowledgePoint relation : list) {
                ids.add(relation.getKnowledgePointId());
                String code = codeById.get(relation.getKnowledgePointId());
                if (code != null) {
                    codes.add(code);
                }
            }
            result.put(questionId, new KpLinks(ids, codes));
        });
        return result;
    }

    private record Snapshot(List<Candidate> candidates, long loadedAt) {
    }

    private record KpLinks(List<Long> ids, List<String> codes) {
        private static final KpLinks EMPTY = new KpLinks(List.of(), List.of());
    }

    private record Candidate(Question question,
                             String stemNormalized, Set<String> stemShingles,
                             String fullNormalized, Set<String> fullShingles,
                             double score) {
        private Candidate withScore(double value) {
            return new Candidate(question, stemNormalized, stemShingles,
                    fullNormalized, fullShingles, value);
        }
    }
}
