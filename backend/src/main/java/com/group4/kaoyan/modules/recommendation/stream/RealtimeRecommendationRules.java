package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;

import java.math.BigDecimal;

/**
 * 实时画像触发推荐的统一规则。
 *
 * <p>流消费者与查询诊断接口必须使用同一套阈值，避免页面提示与后台实际行为不一致。</p>
 */
public final class RealtimeRecommendationRules {

    public static final int QUESTION_COUNT_5M_TARGET = 2;
    public static final int WRONG_COUNT_30M_TARGET = 1;
    public static final BigDecimal CONFUSION_SCORE_TARGET = new BigDecimal("0.30");

    private RealtimeRecommendationRules() {
    }

    public static boolean highNeed(RealtimeProfileView profile) {
        if (profile == null) {
            return false;
        }
        BigDecimal confusion = profile.confusionScore() == null
                ? BigDecimal.ZERO : profile.confusionScore();
        int repeatedQuestions = profile.questionCount5m() == null ? 0 : profile.questionCount5m();
        int recentWrong = profile.wrongCount30m() == null ? 0 : profile.wrongCount30m();
        return repeatedQuestions >= QUESTION_COUNT_5M_TARGET
                || recentWrong >= WRONG_COUNT_30M_TARGET
                || confusion.compareTo(CONFUSION_SCORE_TARGET) >= 0;
    }
}
