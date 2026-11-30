package com.group4.kaoyan.modules.learning.service;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.service.SubjectRecognitionService;
import com.group4.kaoyan.modules.learning.constant.ConfusionType;
import com.group4.kaoyan.modules.learning.dto.KnowledgePointClassification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 知识点识别：全部为确定性规则，不调用 LLM，不编造知识点 ID。
 *
 * <p>优先级：</p>
 * <ol>
 *   <li>检索命中的知识点 ID（confidence 0.90）；</li>
 *   <li>问题文本命中知识点名称/别名，最长词优先（0.85）；</li>
 *   <li>科目识别后该科目只有一个启用知识点（0.60）；</li>
 *   <li>都没有 → 空。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgePointResolver {

    private static final BigDecimal CONF_REFERENCED = new BigDecimal("0.90");
    private static final BigDecimal CONF_TEXT = new BigDecimal("0.85");
    private static final BigDecimal CONF_SUBJECT_ONLY = new BigDecimal("0.60");

    private static final List<String> CONDITION_WORDS =
            List.of("为什么", "是否", "条件", "前提", "适用", "区别");
    private static final List<String> METHOD_WORDS =
            List.of("怎么算", "如何求", "步骤", "方法");
    private static final List<String> CALC_WORDS =
            List.of("算错", "计算错误", "结果不对");
    private static final List<String> CONCEPT_WORDS =
            List.of("没看懂", "不懂", "不理解");
    private static final List<String> FOLLOW_WORDS =
            List.of("再问", "还是", "继续");

    private final KnowledgePointMapper knowledgePointMapper;
    private final KnowledgePointAliasMapper aliasMapper;
    private final SubjectRecognitionService subjectRecognitionService;

    public Optional<KnowledgePointClassification> resolve(String question, List<Long> referencedKpIds) {
        // 1. 检索命中的知识点
        if (referencedKpIds != null) {
            for (Long id : referencedKpIds) {
                if (id == null || id <= 0) {
                    continue;
                }
                KnowledgePoint kp = knowledgePointMapper.selectById(id);
                if (isEnabled(kp)) {
                    return Optional.of(classification(kp, question, CONF_REFERENCED));
                }
            }
        }

        if (question == null || question.isBlank()) {
            return Optional.empty();
        }
        String text = question.trim();

        List<KnowledgePoint> enabled = knowledgePointMapper.selectEnabled();
        if (enabled == null) {
            enabled = List.of();
        }
        Map<Long, KnowledgePoint> byId = new HashMap<>();
        for (KnowledgePoint kp : enabled) {
            if (kp != null && kp.getId() != null) {
                byId.put(kp.getId(), kp);
            }
        }

        // 2. 名称/别名命中，最长词优先
        KnowledgePoint byTerm = matchByTerm(text, enabled, byId);
        if (byTerm != null) {
            return Optional.of(classification(byTerm, question, CONF_TEXT));
        }

        // 3. 科目识别后只有一个启用知识点时才使用
        String subject = subjectRecognitionService.recognize(text);
        if (subject != null) {
            List<KnowledgePoint> sameSubject = enabled.stream()
                    .filter(kp -> kp != null && kp.getId() != null)
                    .filter(kp -> subject.equals(kp.getSubject()))
                    .toList();
            if (sameSubject.size() == 1) {
                return Optional.of(classification(sameSubject.get(0), question, CONF_SUBJECT_ONLY));
            }
        }
        return Optional.empty();
    }

    private KnowledgePoint matchByTerm(String text, List<KnowledgePoint> enabled,
                                       Map<Long, KnowledgePoint> byId) {
        List<Term> terms = new ArrayList<>();
        for (KnowledgePoint kp : enabled) {
            if (kp == null || kp.getId() == null) {
                continue;
            }
            addTerm(terms, kp.getName(), kp);
        }
        List<KnowledgePointAlias> aliases = aliasMapper.selectAllAliases();
        if (aliases != null) {
            for (KnowledgePointAlias alias : aliases) {
                if (alias == null || alias.getKnowledgePointId() == null) {
                    continue;
                }
                KnowledgePoint kp = byId.get(alias.getKnowledgePointId());
                if (kp != null) {
                    addTerm(terms, alias.getAlias(), kp);
                }
            }
        }
        terms.sort(Comparator.comparingInt((Term t) -> t.value.length()).reversed());
        for (Term term : terms) {
            if (text.contains(term.value)) {
                return term.knowledgePoint;
            }
        }
        return null;
    }

    private static void addTerm(List<Term> terms, String value, KnowledgePoint kp) {
        if (value == null || value.isBlank() || value.trim().length() < 2) {
            return;
        }
        terms.add(new Term(value.trim(), kp));
    }

    private KnowledgePointClassification classification(KnowledgePoint kp, String question,
                                                        BigDecimal confidence) {
        return new KnowledgePointClassification(kp.getId(), confusionOf(question).name(), confidence);
    }

    /** 困惑类型关键词规则，按优先级从具体到宽泛。 */
    static ConfusionType confusionOf(String question) {
        if (question == null) {
            return ConfusionType.UNKNOWN;
        }
        if (containsAny(question, CONDITION_WORDS)) {
            return ConfusionType.CONDITION_CONFUSED;
        }
        if (containsAny(question, METHOD_WORDS)) {
            return ConfusionType.METHOD_UNKNOWN;
        }
        if (containsAny(question, CALC_WORDS)) {
            return ConfusionType.CALCULATION_ERROR;
        }
        if (containsAny(question, CONCEPT_WORDS)) {
            return ConfusionType.CONCEPT_MISSING;
        }
        if (containsAny(question, FOLLOW_WORDS)) {
            return ConfusionType.FOLLOW_UP;
        }
        return ConfusionType.UNKNOWN;
    }

    private static boolean containsAny(String text, List<String> words) {
        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEnabled(KnowledgePoint kp) {
        return kp != null && (kp.getStatus() == null || kp.getStatus() == 1);
    }

    private record Term(String value, KnowledgePoint knowledgePoint) {
    }
}
