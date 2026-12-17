package com.group4.kaoyan.modules.interview;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.group4.kaoyan.modules.interview.dto.InterviewQuestionView;
import com.group4.kaoyan.modules.interview.dto.SessionCreatedView;
import com.group4.kaoyan.modules.interview.dto.SessionDetailView;
import com.group4.kaoyan.modules.interview.dto.SessionPageView;
import com.group4.kaoyan.modules.interview.dto.SessionStatusView;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 复试训练接口契约测试：字段名与冻结契约一致，reference_points 绝不外泄，
 * 时间字段序列化为带 +08:00 的 ISO 字符串（与 StudyTaskVO 同一口径）。
 *
 * <p>不启动 Spring 上下文（避免依赖数据库/Rabbit），只校验 JSON 形状。</p>
 */
class InterviewApiContractTest {

    /** 与生产一致：Spring Boot 默认注册 JavaTimeModule 且关闭时间戳输出。 */
    private final ObjectMapper objectMapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    @Test
    void questionViewMustNotLeakReferencePoints() {
        InterviewQuestionView view = new InterviewQuestionView(
                1L, "408", "专业", "请讲一下快速排序的原理。", "MEDIUM", 15, 180);
        JsonNode node = objectMapper.valueToTree(view);
        assertFalse(node.has("referencePoints"), "对外题目视图不得携带 referencePoints");
        assertFalse(node.has("reference_points"), "对外题目视图不得携带 reference_points");
        // 编译期兜底：record 组件里根本不存在该字段
        for (var component : InterviewQuestionView.class.getRecordComponents()) {
            assertFalse(component.getName().toLowerCase().contains("reference"),
                    "InterviewQuestionView 不得声明 reference 相关字段");
        }
        assertEquals(1L, node.get("id").asLong());
        assertEquals("408", node.get("subject").asText());
        assertEquals(15, node.get("prepareSeconds").asInt());
        assertEquals(180, node.get("answerSeconds").asInt());
    }

    @Test
    void createdViewShouldMatchFrozenContract() {
        SessionCreatedView view = new SessionCreatedView(9L,
                new SessionCreatedView.QuestionSnapshot(1L, "请用一分钟做中文自我介绍。",
                        "自我介绍", 15, 120));
        JsonNode node = objectMapper.valueToTree(view);
        assertEquals(9L, node.get("sessionId").asLong());
        assertEquals(1L, node.at("/question/id").asLong());
        assertEquals("请用一分钟做中文自我介绍。", node.at("/question/content").asText());
        assertEquals("自我介绍", node.at("/question/category").asText());
        assertEquals(15, node.at("/question/prepareSeconds").asInt());
        assertEquals(120, node.at("/question/answerSeconds").asInt());
        assertFalse(node.at("/question").has("referencePoints"));
    }

    @Test
    void statusViewShouldMatchFrozenContract() {
        JsonNode uploaded = objectMapper.valueToTree(new SessionStatusView(9L, "UPLOADED"));
        assertEquals(9L, uploaded.get("sessionId").asLong());
        assertEquals("UPLOADED", uploaded.get("status").asText());

        JsonNode analyzing = objectMapper.valueToTree(new SessionStatusView(9L, "ANALYZING"));
        assertEquals("ANALYZING", analyzing.get("status").asText());
    }

    @Test
    void detailViewShouldCarryReportAndPlusEightTime() throws Exception {
        SessionDetailView view = new SessionDetailView(
                9L, 1L,
                new SessionCreatedView.QuestionSnapshot(1L, "请用一分钟做中文自我介绍。",
                        "自我介绍", 15, 120),
                "FINISHED", 62, null,
                SessionDetailView.offset(LocalDateTime.of(2026, 12, 15, 10, 0, 0)),
                SessionDetailView.offset(LocalDateTime.of(2026, 12, 15, 10, 1, 2)),
                SessionDetailView.offset(LocalDateTime.of(2026, 12, 15, 10, 0, 0)),
                new SessionDetailView.ReportView(
                        new BigDecimal("72.50"),
                        new SessionDetailView.DimensionsView(new BigDecimal("75.00"),
                                new BigDecimal("68.00"), new BigDecimal("78.00"),
                                new BigDecimal("69.00")),
                        "各位老师好……",
                        List.of(),
                        List.of("减少口头禅"),
                        new SessionDetailView.MetricsView(new BigDecimal("268.00"), 11, 2),
                        "small-int8"));

        String json = objectMapper.writeValueAsString(view);
        JsonNode node = objectMapper.readTree(json);
        assertEquals("FINISHED", node.get("status").asText());
        assertEquals(72.50, node.at("/report/totalScore").asDouble(), 0.0001);
        assertEquals(75.00, node.at("/report/dimensions/logic").asDouble(), 0.0001);
        assertEquals(68.00, node.at("/report/dimensions/completeness").asDouble(), 0.0001);
        assertEquals(78.00, node.at("/report/dimensions/expression").asDouble(), 0.0001);
        assertEquals(69.00, node.at("/report/dimensions/professional").asDouble(), 0.0001);
        assertEquals(268.00, node.at("/report/metrics/speakRate").asDouble(), 0.0001);
        assertEquals(11, node.at("/report/metrics/fillerCount").asInt());
        assertEquals(2, node.at("/report/metrics/longPauseCount").asInt());
        assertTrue(node.at("/report/suggestions").isArray());
        // 时间带 +08:00（ISO 8601 偏移格式，契约冻结）
        assertTrue(json.contains("+08:00"), "时间字段必须序列化为带 +08:00 的 ISO 字符串");
        assertEquals("2026-12-15T10:01:02+08:00", node.get("submittedAt").asText());
    }

    @Test
    void failedDetailShouldCarryFailReasonWithoutReport() {
        SessionDetailView view = new SessionDetailView(9L, 1L, null, "FAILED", 62,
                "转写服务不可用，请确认 vision-service 已启动", null, null,
                SessionDetailView.offset(LocalDateTime.of(2026, 12, 15, 10, 0, 0)), null);
        JsonNode node = objectMapper.valueToTree(view);
        assertEquals("FAILED", node.get("status").asText());
        assertTrue(node.get("failReason").asText().contains("转写服务不可用"));
        assertTrue(node.get("report").isNull());
    }

    @Test
    void pageViewShouldMatchItemsTotalContract() {
        SessionPageView page = new SessionPageView(List.of(
                SessionPageView.SessionItemView.of(9L, 1L, "请用一分钟做中文自我介绍。",
                        "FINISHED", LocalDateTime.of(2026, 12, 15, 10, 1, 2),
                        LocalDateTime.of(2026, 12, 15, 10, 0, 0))), 1L);
        JsonNode node = objectMapper.valueToTree(page);
        assertEquals(1L, node.get("total").asLong());
        assertTrue(node.get("items").isArray());
        JsonNode item = node.get("items").get(0);
        assertEquals(9L, item.get("id").asLong());
        assertEquals(1L, item.get("questionId").asLong());
        assertEquals("请用一分钟做中文自我介绍。", item.get("questionContent").asText());
        assertEquals("FINISHED", item.get("status").asText());
        assertEquals("2026-12-15T10:01:02+08:00", item.get("submittedAt").asText());
        assertFalse(item.has("report"), "列表项不含报告全文");
        assertFalse(item.has("transcript"), "列表项不含转写全文");
    }
}
