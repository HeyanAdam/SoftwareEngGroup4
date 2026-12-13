package com.group4.kaoyan.modules.persona;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.persona.dto.CheckinResultVO;
import com.group4.kaoyan.modules.persona.dto.CheckinVO;
import com.group4.kaoyan.modules.persona.dto.CheckinWriteRequest;
import com.group4.kaoyan.modules.persona.dto.PersonaOverviewVO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 对外契约测试：返回字段必须是 camelCase，布尔值不能是 0/1，入参非布尔类型必须解析失败。
 */
@DisplayName("数字人接口契约")
class PersonaApiContractTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("settings 返回 camelCase 六个字段，布尔值为 true/false")
    void settingsJsonShape() throws Exception {
        PersonaSettingsVO vo = new PersonaSettingsVO("GENTLE", true, true, true,
                new BigDecimal("0.95"), "DEFAULT");
        JsonNode json = mapper.readTree(mapper.writeValueAsString(vo));

        assertEquals(List.of("mode", "voiceEnabled", "autoRead", "autoMoveEnabled",
                        "speechRate", "avatarStyle"),
                fieldNames(json));
        assertTrue(json.get("voiceEnabled").isBoolean(), "布尔值不能返回 0/1");
        assertTrue(json.get("autoRead").isBoolean());
        assertTrue(json.get("autoMoveEnabled").isBoolean());
        assertEquals("GENTLE", json.get("mode").asText());
    }

    @Test
    @DisplayName("overview 返回 9 个字段，settings 为嵌套对象")
    void overviewJsonShape() throws Exception {
        PersonaOverviewVO vo = new PersonaOverviewVO(
                new PersonaSettingsVO("GENTLE", true, true, true, new BigDecimal("0.95"), "DEFAULT"),
                "下午好，今天先完成一项最小任务，状态会慢慢回来。",
                false, 4, 5, 3, 1, 1, 90);
        JsonNode json = mapper.readTree(mapper.writeValueAsString(vo));

        assertEquals(List.of("settings", "greeting", "todayCheckedIn", "currentStreakDays",
                        "weekCheckinCount", "todayTaskCount", "completedTaskCount",
                        "overdueTaskCount", "estimatedStudyMinutes"),
                fieldNames(json));
        assertTrue(json.get("settings").isObject(), "settings 必须是嵌套对象");
        assertEquals("GENTLE", json.get("settings").get("mode").asText());
        assertEquals(90, json.get("estimatedStudyMinutes").asInt());
    }

    @Test
    @DisplayName("打卡返回 6 个字段，日历条目 5 个字段")
    void checkinJsonShape() throws Exception {
        CheckinResultVO result = new CheckinResultVO("2026-12-08", true, 75, "GOOD", 5, "鼓励语");
        assertEquals(List.of("checkinDate", "checkedIn", "studyMinutes", "mood",
                        "currentStreakDays", "encouragement"),
                fieldNames(mapper.readTree(mapper.writeValueAsString(result))));

        CheckinVO item = new CheckinVO("2026-12-07", 120, "GOOD", "完成数学专项", 4);
        assertEquals(List.of("checkinDate", "studyMinutes", "mood", "note", "currentStreakDays"),
                fieldNames(mapper.readTree(mapper.writeValueAsString(item))));
    }

    @Test
    @DisplayName("打卡入参按 camelCase 反序列化，缺省字段为 null")
    void checkinRequestDeserializes() throws Exception {
        CheckinWriteRequest request = mapper.readValue(
                "{\"studyMinutes\":75,\"mood\":\"GOOD\",\"note\":\"完成了线代和英语阅读\"}",
                CheckinWriteRequest.class);
        assertEquals(75, request.studyMinutes());
        assertEquals("GOOD", request.mood());
        assertEquals("完成了线代和英语阅读", request.note());

        CheckinWriteRequest empty = mapper.readValue("{}", CheckinWriteRequest.class);
        assertEquals(null, empty.studyMinutes());
        assertEquals(null, empty.mood());
    }

    @Test
    @DisplayName("非法 autoMoveEnabled 类型解析失败，交由全局处理器回 400")
    void nonBooleanSwitchIsRejected() {
        assertThrows(JsonProcessingException.class, () -> mapper.readValue(
                "{\"autoMoveEnabled\":\"yes\"}", PersonaSettingsVO.class));
    }

    @Test
    @DisplayName("空列表按数组返回，不是 null")
    void emptyCalendarSerializes() throws Exception {
        String json = mapper.writeValueAsString(List.of());
        assertTrue(json.startsWith("["));
        assertFalse(json.contains("null"));
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new java.util.ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}