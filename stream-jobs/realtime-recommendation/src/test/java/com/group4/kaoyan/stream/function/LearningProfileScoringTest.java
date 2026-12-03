package com.group4.kaoyan.stream.function;

import com.group4.kaoyan.stream.model.LearningEvent;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LearningProfileScoringTest {

    private static final long BASE = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0,
            ZoneOffset.ofHours(8)).toInstant().toEpochMilli();

    @Test
    void repeatedQuestionRaisesConfusionMoreThanFirstQuestion() {
        LearningProfileState state = new LearningProfileState();
        ProfileScoring.apply(question(BASE), state, BASE);
        ProfileScoring.apply(question(BASE + 60_000), state, BASE + 60_000);
        assertEquals(0.20, state.getConfusionScore(), 0.0001);
        assertEquals(2, ProfileScoring.countSince(
                state.getQuestionTimestamps(), BASE + 60_000 - ProfileScoring.FIVE_MINUTES));
    }

    @Test
    void repeatedWrongAndCorrectUpdateExpectedMetrics() {
        LearningProfileState state = new LearningProfileState();
        ProfileScoring.apply(event("EXERCISE_WRONG", BASE), state, BASE);
        ProfileScoring.apply(event("EXERCISE_WRONG", BASE + 60_000), state, BASE + 60_000);
        ProfileScoring.apply(event("EXERCISE_CORRECT", BASE + 120_000), state, BASE + 120_000);
        assertEquals(0.60, state.getConfusionScore(), 0.0001);
        assertEquals(0.10, state.getMasteryScore(), 0.0001);
        assertEquals(2, ProfileScoring.countSince(
                state.getWrongTimestamps(), BASE + 120_000 - ProfileScoring.THIRTY_MINUTES));
        assertEquals(1.0 / 3.0, ProfileScoring.correctRate(state, BASE + 120_000), 0.0001);
    }

    @Test
    void windowsArePrunedAndScoresStayBounded() {
        LearningProfileState state = new LearningProfileState();
        for (int index = 0; index < 8; index++) {
            ProfileScoring.apply(event("EXERCISE_WRONG", BASE + index), state, BASE + index);
        }
        assertEquals(1.0, state.getConfusionScore(), 0.0001);
        long later = BASE + 8 * 24 * 60 * ProfileScoring.MINUTE;
        ProfileScoring.prune(state, later);
        assertEquals(0, state.getWrongTimestamps().size());
        assertEquals(0, state.getQuestionTimestamps().size());
        assertTrue(state.getMasteryScore() <= 1.0);
    }

    @Test
    void sevenDayInactivityDecaysConfusion() {
        LearningProfileState state = new LearningProfileState();
        ProfileScoring.apply(event("EXERCISE_WRONG", BASE), state, BASE);
        ProfileScoring.apply(event("RECOMMENDATION_IMPRESSION", BASE + ProfileScoring.SEVEN_DAYS), state,
                BASE + ProfileScoring.SEVEN_DAYS);
        assertEquals(0.20, state.getConfusionScore(), 0.0001);
    }

    private static LearningEvent question(long at) {
        return event("CHAT_QUESTION_ASKED", at);
    }

    private static LearningEvent event(String type, long at) {
        LearningEvent event = new LearningEvent();
        event.setEventId(type + ":" + at);
        event.setUserId(7L);
        event.setKnowledgePointId(18L);
        event.setSubjectCode("MATH1");
        event.setEventType(type);
        event.setOccurredAt(OffsetDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(at), ZoneOffset.ofHours(8)).toString());
        return event;
    }
}
