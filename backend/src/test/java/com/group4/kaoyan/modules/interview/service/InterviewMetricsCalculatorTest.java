package com.group4.kaoyan.modules.interview.service;

import com.group4.kaoyan.platform.ai.transcribe.LocalTranscribeClient.Segment;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 口语指标纯函数：speakRate / fillerCount / longPauseCount。 */
class InterviewMetricsCalculatorTest {

    @Test
    void speakRateShouldBeCharsPerMinute() {
        // 268 字 / 60 秒 = 268 字/分钟（演示 seed 的口径）
        assertEquals(0, new BigDecimal("268.00")
                .compareTo(InterviewMetricsCalculator.speakRate(268, 60.0)));
        // 49 字 / 62 秒 ≈ 47.42
        assertEquals(0, new BigDecimal("47.42")
                .compareTo(InterviewMetricsCalculator.speakRate(49, 62.0)));
    }

    @Test
    void speakRateShouldReturnZeroForNonPositiveDuration() {
        assertEquals(0, BigDecimal.ZERO.compareTo(InterviewMetricsCalculator.speakRate(100, 0)));
        assertEquals(0, BigDecimal.ZERO.compareTo(InterviewMetricsCalculator.speakRate(100, -3)));
        assertEquals(0, BigDecimal.ZERO.compareTo(InterviewMetricsCalculator.speakRate(0, 60)));
    }

    @Test
    void fillerCountShouldCountAllFourWords() {
        String text = "然后我想说，嗯，就是说这个项目，那个，是我主导的，然后又做了一版。";
        // 然后 x2 + 嗯 x1 + 就是说 x1 + 那个 x1 = 5
        assertEquals(5, InterviewMetricsCalculator.fillerCount(text));
    }

    @Test
    void fillerCountShouldBeNullSafe() {
        assertEquals(0, InterviewMetricsCalculator.fillerCount(null));
        assertEquals(0, InterviewMetricsCalculator.fillerCount(""));
        assertEquals(0, InterviewMetricsCalculator.fillerCount("没有任何口头禅的回答"));
    }

    @Test
    void longPauseCountShouldCountGapsOverTwoSeconds() {
        List<Segment> segments = List.of(
                new Segment(0, 10_000, "第一段"),
                new Segment(13_000, 20_000, "间隔 3 秒，计一次"),
                new Segment(21_000, 30_000, "间隔 1 秒，不计"),
                new Segment(32_500, 40_000, "间隔 2.5 秒，计一次"));
        assertEquals(2, InterviewMetricsCalculator.longPauseCount(segments));
    }

    @Test
    void longPauseCountShouldHandleEmptyAndSingleSegment() {
        assertEquals(0, InterviewMetricsCalculator.longPauseCount(null));
        assertEquals(0, InterviewMetricsCalculator.longPauseCount(List.of()));
        assertEquals(0, InterviewMetricsCalculator.longPauseCount(
                List.of(new Segment(0, 60_000, "只有一段"))));
    }

    @Test
    void longPauseCountShouldTolerateNullElements() {
        List<Segment> segments = new ArrayList<>(Arrays.asList(
                new Segment(0, 10_000, "a"), null, new Segment(20_000, 30_000, "b")));
        assertEquals(0, InterviewMetricsCalculator.longPauseCount(segments));
    }
}
