package com.group4.kaoyan.modules.interview.dto;

import com.group4.kaoyan.common.StudyTimeUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 会话详情视图（契约冻结）。
 *
 * <p>FINISHED 时附 {@code report}（totalScore / dimensions{logic,completeness,expression,professional}
 * / transcript / sentenceFeedback / suggestions / metrics{speakRate,fillerCount,longPauseCount}，
 * 分数两位小数）；FAILED 时附 {@code failReason}。时间字段用 OffsetDateTime，
 * Jackson 默认序列化为带 +08:00 的 ISO 字符串（与 StudyTaskVO 同一口径）。</p>
 */
public record SessionDetailView(
        Long id,
        Long questionId,
        SessionCreatedView.QuestionSnapshot question,
        String status,
        Integer durationSeconds,
        String failReason,
        OffsetDateTime startedAt,
        OffsetDateTime submittedAt,
        OffsetDateTime createTime,
        ReportView report) {

    public static OffsetDateTime offset(LocalDateTime time) {
        return StudyTimeUtils.toOffset(time);
    }

    /** 分数统一两位小数。 */
    public static BigDecimal scale2(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    /** 分析报告：分数两位小数，sentenceFeedback 为 JSON 列原样透传（[{startMs,endMs,text,issue,level}]）。 */
    public record ReportView(
            BigDecimal totalScore,
            DimensionsView dimensions,
            String transcript,
            Object sentenceFeedback,
            List<String> suggestions,
            MetricsView metrics,
            String modelName) {
    }

    public record DimensionsView(BigDecimal logic, BigDecimal completeness,
                                 BigDecimal expression, BigDecimal professional) {
    }

    public record MetricsView(BigDecimal speakRate, Integer fillerCount, Integer longPauseCount) {
    }
}
