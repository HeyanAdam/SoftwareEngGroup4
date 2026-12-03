package com.group4.kaoyan.stream.function;

import com.group4.kaoyan.stream.model.LearningEvent;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

public final class ProfileScoring {

    static final long MINUTE = 60_000L;
    static final long FIVE_MINUTES = 5 * MINUTE;
    static final long THIRTY_MINUTES = 30 * MINUTE;
    static final long SEVEN_DAYS = 7 * 24 * 60 * MINUTE;

    private ProfileScoring() {
    }

    static boolean apply(LearningEvent event, LearningProfileState state, long fallbackNow) {
        long at = eventMillis(event, fallbackNow);
        prune(state, at);
        double beforeMastery = state.getMasteryScore();
        double beforeConfusion = state.getConfusionScore();
        String type = event.getEventType() == null ? "" : event.getEventType();

        switch (type) {
            case "CHAT_QUESTION_ASKED", "QUESTION_ASKED" -> {
                int recent = countSince(state.getQuestionTimestamps(), at - FIVE_MINUTES);
                state.setConfusionScore(clamp(state.getConfusionScore()
                        + (recent == 0 ? 0.05 : 0.15)));
                state.getQuestionTimestamps().add(at);
            }
            case "CHAT_FOLLOW_UP", "FOLLOW_UP_ASKED" ->
                    state.setConfusionScore(clamp(state.getConfusionScore() + 0.10));
            case "ANSWER_NOT_HELPFUL" ->
                    state.setConfusionScore(clamp(state.getConfusionScore() + 0.20));
            case "EXERCISE_WRONG" -> {
                int recent = countSince(state.getWrongTimestamps(), at - THIRTY_MINUTES);
                state.setConfusionScore(clamp(state.getConfusionScore()
                        + (recent == 0 ? 0.25 : 0.35)));
                state.getWrongTimestamps().add(at);
            }
            case "EXERCISE_CORRECT" -> {
                state.setMasteryScore(clamp(state.getMasteryScore() + 0.10));
                state.getCorrectTimestamps().add(at);
            }
            case "RECOMMENDATION_IMPRESSION" ->
                    state.setRecommendationImpressions(state.getRecommendationImpressions() + 1);
            case "RECOMMENDATION_CLICKED" ->
                    state.setRecommendationClicks(state.getRecommendationClicks() + 1);
            default -> {
                // 其他事件只刷新活跃时间和时间窗口。
            }
        }
        if (event.getSubjectCode() != null && !event.getSubjectCode().isBlank()) {
            state.setSubjectCode(event.getSubjectCode());
        }
        decay(state, at);
        state.setLastActiveAt(Math.max(state.getLastActiveAt(), at));
        if (event.getMessageId() != null) {
            state.setLastMessageId(event.getMessageId());
        }
        prune(state, at);
        boolean scoreChanged = Double.compare(beforeMastery, state.getMasteryScore()) != 0
                || Double.compare(beforeConfusion, state.getConfusionScore()) != 0;
        if (scoreChanged) {
            state.setPendingRecommendationChange(true);
        }
        return scoreChanged;
    }

    static void prune(LearningProfileState state, long now) {
        pruneBefore(state.getQuestionTimestamps(), now - FIVE_MINUTES);
        // 答错列表保留 7 天用于正确率；wrongCount30m 在读取画像时再按 30 分钟过滤。
        pruneBefore(state.getWrongTimestamps(), now - SEVEN_DAYS);
        pruneBefore(state.getCorrectTimestamps(), now - SEVEN_DAYS);
    }

    static int countSince(List<Long> timestamps, long since) {
        int count = 0;
        for (Long timestamp : timestamps) {
            if (timestamp != null && timestamp >= since) {
                count++;
            }
        }
        return count;
    }

    public static long eventMillis(LearningEvent event, long fallbackNow) {
        String occurredAt = event.getOccurredAt();
        if (occurredAt == null || occurredAt.isBlank()) {
            return fallbackNow;
        }
        try {
            return OffsetDateTime.parse(occurredAt).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            try {
                return Instant.parse(occurredAt).toEpochMilli();
            } catch (Exception ignoredAgain) {
                return fallbackNow;
            }
        }
    }

    static double correctRate(LearningProfileState state, long now) {
        int correct = countSince(state.getCorrectTimestamps(), now - SEVEN_DAYS);
        int wrong = countSince(state.getWrongTimestamps(), now - SEVEN_DAYS);
        return totalRate(correct, correct + wrong);
    }

    static double clickRate(LearningProfileState state) {
        return totalRate(state.getRecommendationClicks(), state.getRecommendationImpressions());
    }

    private static void decay(LearningProfileState state, long at) {
        long last = state.getLastActiveAt();
        if (last <= 0 || at <= last) {
            return;
        }
        if (at - last >= 14 * 24 * 60 * MINUTE) {
            state.setConfusionScore(clamp(state.getConfusionScore() * 0.60));
        } else if (at - last >= SEVEN_DAYS) {
            state.setConfusionScore(clamp(state.getConfusionScore() * 0.80));
        }
    }

    private static double totalRate(int numerator, int denominator) {
        if (denominator <= 0) {
            return 0.0;
        }
        return round4((double) numerator / denominator);
    }

    private static void pruneBefore(List<Long> values, long cutoff) {
        values.removeIf(value -> value == null || value < cutoff);
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, round4(value)));
    }

    private static double round4(double value) {
        return Math.round(value * 10_000.0) / 10_000.0;
    }
}
