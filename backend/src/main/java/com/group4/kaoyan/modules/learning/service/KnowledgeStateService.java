package com.group4.kaoyan.modules.learning.service;

import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.entity.UserKnowledgeState;
import com.group4.kaoyan.modules.learning.mapper.LearningEventMapper;
import com.group4.kaoyan.modules.learning.mapper.UserKnowledgeStateMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 知识点状态计算。
 *
 * <p>只有 {@code created=true} 的事件才更新状态；重复事件（REST 兜底、异步重试）
 * 只返回当前状态，绝不重复加分。</p>
 *
 * <p>所有分数在 0~1 之间，时间衰减只作用于短期困惑：超过 14 天乘 0.60，
 * 超过 7 天乘 0.80。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeStateService {

    private static final BigDecimal ZERO = new BigDecimal("0.0000");
    private static final BigDecimal ONE = new BigDecimal("1.0000");
    private static final BigDecimal C_0_05 = new BigDecimal("0.05");
    private static final BigDecimal C_0_10 = new BigDecimal("0.10");
    private static final BigDecimal C_0_15 = new BigDecimal("0.15");
    private static final BigDecimal C_0_20 = new BigDecimal("0.20");
    private static final BigDecimal C_0_25 = new BigDecimal("0.25");
    private static final BigDecimal C_0_35 = new BigDecimal("0.35");
    private static final BigDecimal C_0_55 = new BigDecimal("0.55");
    private static final BigDecimal C_0_75 = new BigDecimal("0.75");
    private static final BigDecimal DECAY_14D = new BigDecimal("0.60");
    private static final BigDecimal DECAY_7D = new BigDecimal("0.80");

    private final UserKnowledgeStateMapper stateMapper;
    private final LearningEventMapper eventMapper;
    private final Clock studyClock;

    /**
     * 应用一条学习事件。
     *
     * @return 知识点状态；事件没有关联知识点时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public KnowledgeStateView apply(Long userId, LearningEvent event, boolean created) {
        if (event == null || event.getKnowledgePointId() == null) {
            return null;
        }
        if (!created) {
            return view(stateMapper.selectByUserAndKp(userId, event.getKnowledgePointId()));
        }

        LocalDateTime at = event.getOccurredAt() != null
                ? event.getOccurredAt() : LocalDateTime.now(studyClock);
        UserKnowledgeState state = loadOrCreate(userId, event.getKnowledgePointId(), at);

        decay(state, at);
        applyEvent(state, event, at);

        // 分类事件是对同一次提问的派生结果，不单独计证据；
        // 否则一次提问同时写 QUESTION_ASKED + QUESTION_CLASSIFIED 会让证据直接到 2，
        // 首问就点亮“薄弱”标签，违反契约“首次提问只算困惑候选”。
        if (!LearningEventType.QUESTION_CLASSIFIED.name().equals(event.getEventType())) {
            state.setEvidenceCount(nvl(state.getEvidenceCount()) + 1);
        }
        state.setLastEventAt(at);
        state.setUpdateTime(LocalDateTime.now(studyClock));
        stateMapper.update(state);
        return view(state);
    }

    /** 读取当前状态；无记录返回 null。 */
    public KnowledgeStateView current(Long userId, Long knowledgePointId) {
        if (userId == null || knowledgePointId == null) {
            return null;
        }
        return view(stateMapper.selectByUserAndKp(userId, knowledgePointId));
    }

    private void applyEvent(UserKnowledgeState state, LearningEvent event, LocalDateTime at) {
        String type = event.getEventType();

        // 低置信度识别只做短期困惑，不提高长期薄弱，也不改掌握度
        BigDecimal confidence = event.getConfidence();
        boolean lowConfidence = confidence != null
                && confidence.compareTo(C_0_55) >= 0
                && confidence.compareTo(C_0_75) < 0;
        if (lowConfidence) {
            addConfusion(state, C_0_05);
            return;
        }

        switch (type) {
            case "QUESTION_ASKED" -> {
                int count = countWithin(state, event, LearningEventType.QUESTION_ASKED, at);
                if (count <= 1) {
                    addConfusion(state, C_0_05);
                } else {
                    addConfusion(state, C_0_15);
                    state.setRepeatedCount7d(nvl(state.getRepeatedCount7d()) + 1);
                }
            }
            case "FOLLOW_UP_ASKED" -> addConfusion(state, C_0_10);
            case "ANSWER_NOT_HELPFUL" -> addConfusion(state, C_0_20);
            case "EXERCISE_WRONG" -> {
                int count = countWithin(state, event, LearningEventType.EXERCISE_WRONG, at);
                addConfusion(state, count <= 1 ? C_0_25 : C_0_35);
                state.setWrongCount7d(nvl(state.getWrongCount7d()) + 1);
            }
            case "EXERCISE_CORRECT" -> {
                BigDecimal delta = event.getValue() != null ? event.getValue() : C_0_10;
                state.setMasteryScore(clamp(nvl(state.getMasteryScore()).add(delta)));
            }
            default -> {
                // 其他事件只累加证据数，不改分数
            }
        }
    }

    private int countWithin(UserKnowledgeState state, LearningEvent event,
                            LearningEventType type, LocalDateTime at) {
        return eventMapper.countByUserKpTypeSince(
                event.getUserId(), state.getKnowledgePointId(), type.name(), at.minusDays(7));
    }

    private void decay(UserKnowledgeState state, LocalDateTime at) {
        LocalDateTime last = state.getLastEventAt();
        if (last == null) {
            return;
        }
        BigDecimal confusion = nvl(state.getShortTermConfusion());
        if (last.isBefore(at.minusDays(14))) {
            state.setShortTermConfusion(clamp(confusion.multiply(DECAY_14D)));
        } else if (last.isBefore(at.minusDays(7))) {
            state.setShortTermConfusion(clamp(confusion.multiply(DECAY_7D)));
        }
    }

    private void addConfusion(UserKnowledgeState state, BigDecimal delta) {
        state.setShortTermConfusion(clamp(nvl(state.getShortTermConfusion()).add(delta)));
    }

    private UserKnowledgeState loadOrCreate(Long userId, Long knowledgePointId, LocalDateTime at) {
        UserKnowledgeState state = stateMapper.selectByUserAndKp(userId, knowledgePointId);
        if (state != null) {
            return state;
        }
        LocalDateTime now = LocalDateTime.now(studyClock);
        UserKnowledgeState fresh = new UserKnowledgeState();
        fresh.setUserId(userId);
        fresh.setKnowledgePointId(knowledgePointId);
        fresh.setMasteryScore(ZERO);
        fresh.setShortTermConfusion(ZERO);
        fresh.setEvidenceCount(0);
        fresh.setQuestionCount7d(0);
        fresh.setWrongCount7d(0);
        fresh.setRepeatedCount7d(0);
        fresh.setLastEventAt(null);
        fresh.setLastRecommendedAt(null);
        fresh.setVersion(0);
        fresh.setCreateTime(now);
        fresh.setUpdateTime(now);
        try {
            stateMapper.insert(fresh);
            return fresh;
        } catch (DataIntegrityViolationException e) {
            UserKnowledgeState winner = stateMapper.selectByUserAndKp(userId, knowledgePointId);
            if (winner != null) {
                return winner;
            }
            throw e;
        }
    }

    private KnowledgeStateView view(UserKnowledgeState state) {
        if (state == null) {
            return null;
        }
        return new KnowledgeStateView(
                nvl(state.getMasteryScore()),
                nvl(state.getShortTermConfusion()),
                nvl(state.getEvidenceCount()),
                labelOf(state));
    }

    private String labelOf(UserKnowledgeState state) {
        return labelOf(nvl(state.getMasteryScore()), nvl(state.getEvidenceCount()));
    }

    /**
     * 可复用的薄弱标签口径（报告页、今日页、知识状态列表共用一份阈值）。
     *
     * <p>证据不足（{@code < 2}）返回 {@code null}，不在第一次提问就贴“薄弱”标签；
     * 掌握度 {@code < 0.30} → 继续巩固，{@code 0.30 ~ 0.60} → 针对练习，{@code > 0.60} → 专项突破。</p>
     */
    public static String labelOf(BigDecimal mastery, int evidence) {
        if (evidence < 2 || mastery == null) {
            return null;
        }
        if (mastery.compareTo(new BigDecimal("0.30")) < 0) {
            return "继续巩固";
        }
        if (mastery.compareTo(new BigDecimal("0.60")) <= 0) {
            return "针对练习";
        }
        return "专项突破";
    }

    private static BigDecimal clamp(BigDecimal value) {
        if (value.compareTo(ZERO) < 0) {
            return ZERO;
        }
        if (value.compareTo(ONE) > 0) {
            return ONE;
        }
        return value.setScale(4, RoundingMode.HALF_UP);
    }

    private static int nvl(Integer value) {
        return value == null ? 0 : value;
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }
}
