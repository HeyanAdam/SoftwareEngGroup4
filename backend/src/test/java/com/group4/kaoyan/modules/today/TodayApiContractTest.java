package com.group4.kaoyan.modules.today;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.today.controller.KnowledgeStateController;
import com.group4.kaoyan.modules.today.controller.TodayController;
import com.group4.kaoyan.modules.today.controller.WrongQuestionController;
import com.group4.kaoyan.modules.today.dto.DeepLinkVO;
import com.group4.kaoyan.modules.today.dto.PageResult;
import com.group4.kaoyan.modules.today.dto.TodayOverviewVO;
import com.group4.kaoyan.modules.today.dto.WeakKnowledgePointVO;
import com.group4.kaoyan.modules.today.port.TodayNoticeItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("今日页与学习状态 REST 契约")
class TodayApiContractTest {

    private static final ZoneOffset OFFSET = ZoneOffset.ofHours(8);

    private final ObjectMapper mapper = new ObjectMapper()
            .findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    @DisplayName("overview 顶层字段与冻结 DTO 一致，空列表是 []")
    void overviewMatchesFrozenDto() throws Exception {
        TodayOverviewVO vo = new TodayOverviewVO(
                OffsetDateTime.of(2026, 12, 16, 9, 0, 0, 0, OFFSET),
                new TodayOverviewVO.UserBrief(10001L, "演示学生", null),
                new TodayOverviewVO.Countdown(LocalDate.of(2027, 12, 25), 374, null),
                new TodayOverviewVO.PersonaBrief("SCHOLAR", "早上好", "FOCUSED", true),
                new TodayOverviewVO.TodayPlan(1L, LocalDate.of(2026, 12, 16), "今日学习",
                        new TodayOverviewVO.Summary(1, 4, 25, 0),
                        List.of(new TodayOverviewVO.Task(12L, "错题重做", "专业课", 10, "TODO",
                                true, 55, 0, 8L, 3001L, "WRONG_BOOK",
                                DeepLinkVO.question(3001L)))),
                List.of(new WeakKnowledgePointVO(5L, "级数的敛散性", "数学一",
                        new BigDecimal("0.32"), "针对练习", 5, 7,
                        OffsetDateTime.of(2026, 12, 16, 6, 0, 0, 0, OFFSET),
                        DeepLinkVO.knowledgePoint(5L))),
                List.of(),
                List.of(),
                null,
                List.of(new TodayNoticeItem(1L, "CALENDAR", "预报名开始",
                        LocalDate.of(2026, 9, 24), -83)),
                new TodayOverviewVO.Badges(1, 1, 1),
                List.of());

        JsonNode json = mapper.readTree(mapper.writeValueAsString(R.ok(vo))).path("data");

        assertTrue(json.has("serverTime"));
        assertTrue(json.has("user"));
        assertTrue(json.has("countdown"));
        assertTrue(json.has("persona"));
        assertTrue(json.has("todayPlan"));
        assertTrue(json.has("weakKnowledgePoints"));
        assertTrue(json.has("reviewQuestions"));
        assertTrue(json.has("recommendations"));
        assertTrue(json.has("recentChat"));
        assertTrue(json.has("notices"));
        assertTrue(json.has("badges"));
        assertTrue(json.has("degraded"));

        assertEquals(12, json.size());
        assertTrue(json.path("reviewQuestions").isArray());
        assertEquals(0, json.path("reviewQuestions").size());
        assertTrue(json.path("degraded").isArray());
        assertTrue(json.path("recentChat").isNull());
        assertEquals("2027-12-25", json.path("countdown").path("examDate").asText());
        assertTrue(json.path("serverTime").asText().endsWith("+08:00"));
        assertEquals("2026-12-16", json.path("todayPlan").path("planDate").asText());
        assertEquals("TODO", json.path("todayPlan").path("tasks").get(0).path("status").asText());
        assertEquals("/practice/question/3001",
                json.path("todayPlan").path("tasks").get(0).path("deepLink").path("path").asText());
        assertEquals("0.32", json.path("weakKnowledgePoints").get(0)
                .path("masteryScore").asText());
        assertEquals("/learn/qa?kp=5",
                json.path("weakKnowledgePoints").get(0).path("deepLink").path("path").asText());
        assertEquals("2026-09-24", json.path("notices").get(0).path("date").asText());
    }

    @Test
    @DisplayName("分页结构是 items + total，不是 list/page_num")
    void pageResultUsesItemsAndTotal() throws Exception {
        JsonNode json = mapper.readTree(mapper.writeValueAsString(
                R.ok(PageResult.of(List.of("a"), 1)))).path("data");

        assertTrue(json.has("items"));
        assertTrue(json.has("total"));
        assertFalse(json.has("list"));
        assertFalse(json.has("page_num"));
        assertFalse(json.has("page_size"));
    }

    @Test
    @DisplayName("三个 Controller 的权限码与手册 §10 一致")
    void controllersDeclareExpectedPermissions() throws Exception {
        SaCheckPermission today = TodayController.class.getMethod("overview")
                .getAnnotation(SaCheckPermission.class);
        SaCheckPermission knowledge = KnowledgeStateController.class.getMethod(
                        "list", String.class, Boolean.class, Integer.class, Integer.class)
                .getAnnotation(SaCheckPermission.class);
        SaCheckPermission list = WrongQuestionController.class.getMethod(
                        "list", Long.class, String.class, Integer.class, Integer.class)
                .getAnnotation(SaCheckPermission.class);
        SaCheckPermission mastered = WrongQuestionController.class.getMethod(
                        "markMastered", Long.class)
                .getAnnotation(SaCheckPermission.class);

        assertArrayEquals(new String[]{PermissionConstants.TODAY_VIEW}, today.value());
        assertArrayEquals(new String[]{PermissionConstants.KNOWLEDGE_STATE_VIEW}, knowledge.value());
        assertArrayEquals(new String[]{PermissionConstants.KNOWLEDGE_STATE_VIEW}, list.value());
        assertArrayEquals(new String[]{PermissionConstants.KNOWLEDGE_STATE_VIEW}, mastered.value());
        assertEquals("today:view", PermissionConstants.TODAY_VIEW);
        assertEquals("knowledge-state:view", PermissionConstants.KNOWLEDGE_STATE_VIEW);
    }
}