package com.group4.kaoyan.modules.interview.service;

import com.group4.kaoyan.platform.ai.transcribe.LocalTranscribeClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 口语指标纯函数计算（Java 侧算，不依赖模型）：
 *
 * <ul>
 *   <li>speakRate：字/分钟 = charCount / (durationSeconds / 60)，两位小数；</li>
 *   <li>fillerCount：口头禅「然后/嗯/就是说/那个」出现总次数；</li>
 *   <li>longPauseCount：相邻 segment 间隔 &gt; 2 秒的次数。</li>
 * </ul>
 */
public final class InterviewMetricsCalculator {

    /** 口头禅清单（契约冻结的四个词）。 */
    public static final List<String> FILLER_WORDS = List.of("然后", "嗯", "就是说", "那个");

    /** 长停顿阈值：相邻片段间隔超过 2000ms 记一次。 */
    public static final long LONG_PAUSE_MILLIS = 2000L;

    private InterviewMetricsCalculator() {
    }

    /** 语速（字/分钟）：时长非正时返回 0，不抛异常。 */
    public static BigDecimal speakRate(int charCount, double durationSeconds) {
        if (charCount <= 0 || durationSeconds <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(charCount)
                .multiply(BigDecimal.valueOf(60))
                .divide(BigDecimal.valueOf(durationSeconds), 2, RoundingMode.HALF_UP);
    }

    /** 口头禅计数：null 安全，逐词扫描非重叠出现次数。 */
    public static int fillerCount(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (String word : FILLER_WORDS) {
            int from = 0;
            int idx;
            while ((idx = text.indexOf(word, from)) >= 0) {
                count++;
                from = idx + word.length();
            }
        }
        return count;
    }

    /** 长停顿计数：按片段给定顺序，next.start - prev.end > 2s 记一次。 */
    public static int longPauseCount(List<LocalTranscribeClient.Segment> segments) {
        if (segments == null || segments.size() < 2) {
            return 0;
        }
        int count = 0;
        for (int i = 1; i < segments.size(); i++) {
            LocalTranscribeClient.Segment prev = segments.get(i - 1);
            LocalTranscribeClient.Segment next = segments.get(i);
            if (prev == null || next == null) {
                continue;
            }
            if (next.start() - prev.end() > LONG_PAUSE_MILLIS) {
                count++;
            }
        }
        return count;
    }
}
