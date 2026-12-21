package com.group4.kaoyan.modules.recommendation.service;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.learning.constant.ConfusionType;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.question.entity.QuestionAttempt;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import com.group4.kaoyan.modules.recommendation.mapper.RecommendationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 题库候选检索与排序。
 *
 * <p>硬过滤：科目、APPROVED+PUBLISHED、PRIMARY 知识点、7 天内未做过、24 小时内未推荐过、
 * 同知识点 24 小时冷却。没有合格题返回空列表，<b>绝不伪造题目</b>。</p>
 */
@Service
@RequiredArgsConstructor
public class QuestionRecommendationService {

    private static final BigDecimal W_KNOWLEDGE = new BigDecimal("0.40");
    private static final BigDecimal W_CONFUSION = new BigDecimal("0.25");
    private static final BigDecimal W_DIFFICULTY = new BigDecimal("0.15");
    private static final BigDecimal W_NOVELTY = new BigDecimal("0.10");
    private static final BigDecimal W_HISTORY = new BigDecimal("0.10");
    private static final BigDecimal W_RECENT_WRONG = new BigDecimal("0.15");

    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final QuestionAttemptMapper attemptMapper;
    private final RecommendationMapper recommendationMapper;
    private final Clock studyClock;

    public record Candidate(Question question, BigDecimal score,
                            String reasonCode, List<String> reasonTags) {
    }

    public List<Candidate> findCandidates(Long userId, KnowledgePoint kp, ConfusionType confusion,
                                          KnowledgeStateView state, int limit) {
        return findCandidates(userId, kp, confusion, state, limit, null, false);
    }

    /**
     * Flink 画像推荐使用独立冷却场景，不受历史 CHAT 推荐影响。
     */
    public List<Candidate> findRealtimeCandidates(Long userId, KnowledgePoint kp,
                                                  ConfusionType confusion,
                                                  KnowledgeStateView state, int limit) {
        return findRealtimeCandidates(userId, kp, confusion, state, limit, false);
    }

    /**
     * 错题驱动的实时推荐：在常规知识点、难度和历史表现权重之外，额外优先
     * 与最近错题题型一致的变式题，避开 7 天内已经做过的原题。
     */
    public List<Candidate> findRealtimeCandidates(Long userId, KnowledgePoint kp,
                                                  ConfusionType confusion,
                                                  KnowledgeStateView state, int limit,
                                                  boolean recentWrong) {
        return findCandidates(userId, kp, confusion, state, limit,
                "REALTIME_PROFILE", recentWrong);
    }

    private List<Candidate> findCandidates(Long userId, KnowledgePoint kp, ConfusionType confusion,
                                           KnowledgeStateView state, int limit, String scene,
                                           boolean recentWrong) {
        if (kp == null || kp.getId() == null || kp.getSubject() == null) {
            return List.of();
        }
        LocalDateTime now = LocalDateTime.now(studyClock);

        // 同知识点 24 小时冷却
        if (scene == null) {
            int recentKnowledgePointRecommendations = recommendationMapper.countRecentByKnowledgePoint(
                    userId, kp.getId(), now.minusHours(24));
            if (recentKnowledgePointRecommendations > 0) {
                return List.of();
            }
        }

        Set<Long> linked = new HashSet<>(questionKpMapper.selectQuestionIdsByKp(kp.getId()));
        if (linked.isEmpty()) {
            return List.of();
        }

        Set<Long> done30d = questionIds(attemptMapper.selectRecentByUser(userId, now.minusDays(30)));
        LocalDateTime sevenDaysAgo = now.minusDays(7);
        Set<Long> done7d = questionIds(attemptMapper.selectRecentByUser(userId, sevenDaysAgo));
        List<Long> recentQuestionIds = scene == null
                ? recommendationMapper.selectRecentQuestionIds(userId, now.minusHours(24))
                : recommendationMapper.selectRecentQuestionIdsByScene(
                        userId, scene, now.minusHours(24));
        Set<Long> recommended24h = new HashSet<>(recentQuestionIds == null
                ? List.of() : recentQuestionIds);

        List<QuestionAttempt> recent30 = attemptMapper.selectRecentByUser(userId, now.minusDays(30));
        BigDecimal historyFactor = historyFactor(recent30, linked);
        List<Question> published = questionMapper.selectPublishedBySubject(kp.getSubject());
        Question recentWrongQuestion = recentWrong
                ? latestWrongQuestion(recent30, linked, published) : null;

        boolean lowMastery = state == null
                || state.masteryScore() == null
                || state.masteryScore().compareTo(new BigDecimal("0.30")) < 0
                || state.evidenceCount() < 2;
        String expectedDifficulty = expectedDifficulty(state, confusion, recent30, linked);
        boolean lastTwoCorrect = lastTwoCorrect(recent30, linked);

        List<Candidate> candidates = new ArrayList<>();
        for (Question q : published) {
            if (q == null || q.getId() == null || !linked.contains(q.getId())) {
                continue;
            }
            // 科目字段可能被历史 AI 出题错误写成原知识点科目；题号族是正式题库的硬边界。
            // 例如数学一题只认 Q_MATH1，408 只认 Q_408，避免“数学知识点匹配到数据结构题”。
            if (!curatedForSubject(q, kp.getSubject())) {
                continue;
            }
            if (done7d.contains(q.getId()) || recommended24h.contains(q.getId())) {
                continue;
            }

            BigDecimal confusionScore = confusionMatch(q, confusion, lowMastery);
            BigDecimal difficultyScore = difficultyMatch(expectedDifficulty, q.getDifficulty());
            BigDecimal novelty = done30d.contains(q.getId())
                    ? new BigDecimal("0.4") : new BigDecimal("1.0");

            BigDecimal score = W_KNOWLEDGE
                    .add(W_CONFUSION.multiply(confusionScore))
                    .add(W_DIFFICULTY.multiply(difficultyScore))
                    .add(W_NOVELTY.multiply(novelty))
                    .add(W_HISTORY.multiply(historyFactor))
                    .add(recentWrong
                            ? W_RECENT_WRONG.multiply(wrongTypeMatch(q, recentWrongQuestion))
                            : BigDecimal.ZERO)
                    .setScale(4, RoundingMode.HALF_UP);

            String reasonCode = recentWrong
                    ? "RECENT_WRONG"
                    : confusion == null || confusion == ConfusionType.UNKNOWN
                    ? "KNOWLEDGE_PRACTICE" : confusion.name();

            List<String> tags = new ArrayList<>();
            if (recentWrong) {
                tags.add("错题强化");
                if (sameQuestionType(q, recentWrongQuestion)) {
                    tags.add("同题型备选");
                }
            }
            if (confusion == ConfusionType.CONDITION_CONFUSED) {
                tags.add("条件混淆");
            } else if (confusion == ConfusionType.METHOD_UNKNOWN
                    || confusion == ConfusionType.CALCULATION_ERROR) {
                tags.add("方法待巩固");
            } else if (confusion == ConfusionType.CONCEPT_MISSING) {
                tags.add("概念待补");
            }
            if (difficultyScore.compareTo(BigDecimal.ONE) == 0) {
                tags.add("难度匹配");
            }
            if (novelty.compareTo(BigDecimal.ONE) == 0) {
                tags.add("新题");
            }
            if (tags.isEmpty()) {
                tags.add("知识点练习");
            }
            candidates.add(new Candidate(q, score, reasonCode, List.copyOf(tags)));
        }

        int realLimit = limit <= 0 ? 3 : Math.min(limit, 3);
        return candidates.stream()
                .sorted(Comparator.comparing(Candidate::score).reversed()
                        .thenComparing(c -> c.question().getId()))
                .limit(realLimit)
                .toList();
    }

    private boolean curatedForSubject(Question question, String subject) {
        String code = question == null || question.getQuestionCode() == null
                ? "" : question.getQuestionCode().trim();
        if (code.startsWith("Q_AI_")) {
            return false;
        }
        if (subject == null) {
            return false;
        }
        if (subject.contains("数学一") || "MATH1".equalsIgnoreCase(subject)) {
            return code.startsWith("Q_MATH1_");
        }
        if (subject.contains("408") || "CS408".equalsIgnoreCase(subject)) {
            return code.startsWith("Q_408_");
        }
        if ("专业课".equals(subject)) {
            return code.startsWith("Q_DS_");
        }
        return !code.isBlank();
    }

    /**
     * 最近错题只从仍然有效且与当前知识点关联的已发布题目中选取。
     * attemptMapper 已按开始时间倒序返回，遇到的第一条未掌握错题即最近错题。
     */
    private Question latestWrongQuestion(List<QuestionAttempt> attempts, Set<Long> linked,
                                         List<Question> published) {
        if (attempts == null || attempts.isEmpty() || published == null || published.isEmpty()) {
            return null;
        }
        java.util.Map<Long, Question> byId = new java.util.HashMap<>();
        for (Question question : published) {
            if (question != null && question.getId() != null) {
                byId.put(question.getId(), question);
            }
        }
        for (QuestionAttempt attempt : attempts) {
            if (attempt != null && Boolean.FALSE.equals(attempt.getCorrect())
                    && attempt.getQuestionId() != null
                    && linked.contains(attempt.getQuestionId())
                    && !Boolean.TRUE.equals(attempt.getMastered())) {
                return byId.get(attempt.getQuestionId());
            }
        }
        return null;
    }

    private BigDecimal wrongTypeMatch(Question candidate, Question recentWrongQuestion) {
        if (recentWrongQuestion == null) {
            return new BigDecimal("0.50");
        }
        return sameQuestionType(candidate, recentWrongQuestion)
                ? BigDecimal.ONE : new BigDecimal("0.30");
    }

    private boolean sameQuestionType(Question candidate, Question recentWrongQuestion) {
        return candidate != null && recentWrongQuestion != null
                && candidate.getType() != null
                && candidate.getType().equals(recentWrongQuestion.getType());
    }

    private Set<Long> questionIds(List<QuestionAttempt> attempts) {
        Set<Long> ids = new HashSet<>();
        if (attempts != null) {
            for (QuestionAttempt a : attempts) {
                if (a != null && a.getQuestionId() != null) {
                    ids.add(a.getQuestionId());
                }
            }
        }
        return ids;
    }

    private BigDecimal historyFactor(List<QuestionAttempt> attempts, Set<Long> linked) {
        int total = 0;
        int correct = 0;
        for (QuestionAttempt a : attempts) {
            if (a == null || a.getQuestionId() == null || !linked.contains(a.getQuestionId())
                    || a.getCorrect() == null) {
                continue;
            }
            total++;
            if (a.getCorrect()) {
                correct++;
            }
        }
        if (total == 0) {
            return new BigDecimal("0.7"); // 无历史时取中性值
        }
        double ratio = (double) correct / total;
        if (ratio < 0.5) {
            return new BigDecimal("1.0");
        }
        if (ratio <= 0.8) {
            return new BigDecimal("0.7");
        }
        return new BigDecimal("0.4");
    }

    private boolean lastTwoCorrect(List<QuestionAttempt> attempts, Set<Long> linked) {
        int seen = 0;
        for (QuestionAttempt a : attempts) {
            if (a == null || a.getQuestionId() == null || !linked.contains(a.getQuestionId())
                    || a.getCorrect() == null) {
                continue;
            }
            if (!a.getCorrect()) {
                return false;
            }
            seen++;
            if (seen >= 2) {
                return true;
            }
        }
        return false;
    }

    private String expectedDifficulty(KnowledgeStateView state, ConfusionType confusion,
                                      List<QuestionAttempt> attempts, Set<Long> linked) {
        boolean lowMastery = state == null || state.masteryScore() == null
                || state.masteryScore().compareTo(new BigDecimal("0.30")) < 0
                || state.evidenceCount() < 2;
        if (lowMastery) {
            return "EASY";
        }
        if (confusion == ConfusionType.CONDITION_CONFUSED) {
            return "EASY";
        }
        if (confusion == ConfusionType.METHOD_UNKNOWN
                || confusion == ConfusionType.CALCULATION_ERROR) {
            return "MEDIUM";
        }
        if (state.masteryScore().compareTo(new BigDecimal("0.60")) > 0
                && lastTwoCorrect(attempts, linked)) {
            return "HARD";
        }
        return "MEDIUM";
    }

    private BigDecimal confusionMatch(Question question, ConfusionType confusion, boolean lowMastery) {
        String type = question.getType() == null ? "" : question.getType();
        if (confusion == ConfusionType.CONDITION_CONFUSED) {
            if ("SINGLE_CHOICE".equals(type)) return BigDecimal.ONE;
            if ("TRUE_FALSE".equals(type)) return new BigDecimal("0.6");
            return new BigDecimal("0.3");
        }
        if (confusion == ConfusionType.METHOD_UNKNOWN
                || confusion == ConfusionType.CALCULATION_ERROR) {
            if ("CALCULATION".equals(type) || "SHORT_ANSWER".equals(type)) return BigDecimal.ONE;
            if ("SINGLE_CHOICE".equals(type)) return new BigDecimal("0.6");
            return new BigDecimal("0.3");
        }
        if (lowMastery) {
            if ("TRUE_FALSE".equals(type)) return BigDecimal.ONE;
            if ("SINGLE_CHOICE".equals(type)) return new BigDecimal("0.6");
        }
        return new BigDecimal("0.4");
    }

    private BigDecimal difficultyMatch(String expected, String actual) {
        int gap = Math.abs(difficultyIndex(expected) - difficultyIndex(actual));
        if (gap == 0) return BigDecimal.ONE;
        if (gap == 1) return new BigDecimal("0.6");
        return new BigDecimal("0.2");
    }

    private int difficultyIndex(String difficulty) {
        if ("EASY".equals(difficulty)) return 0;
        if ("HARD".equals(difficulty)) return 2;
        return 1;
    }
}
