package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.modules.persona.entity.UserPersonaSetting;
import com.group4.kaoyan.modules.persona.mapper.PersonaSettingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 模式指令测试：三种模式文案不同、含安全约束、异常回退温柔模式。
 */
@DisplayName("伴学模式指令 Service")
class PersonaInstructionServiceTest {

    private static final long USER_ID = 2L;

    private PersonaSettingMapper mapper;
    private PersonaInstructionService service;

    @BeforeEach
    void setUp() {
        mapper = mock(PersonaSettingMapper.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-09T02:00:00Z"), ZoneId.of("Asia/Shanghai"));
        service = new PersonaInstructionService(new PersonaSettingsService(mapper, clock));
    }

    @Test
    @DisplayName("学霸模式返回结构化高密度指令")
    void scholarInstruction() {
        String text = service.instructionOf("SCHOLAR");
        assertTrue(text.startsWith("当前为学霸模式"));
        assertTrue(text.contains("高频练习建议"));
    }

    @Test
    @DisplayName("严管模式强调截止时间与复盘")
    void strictInstruction() {
        String text = service.instructionOf("STRICT");
        assertTrue(text.startsWith("当前为严管模式"));
        assertTrue(text.contains("截止时间"));
    }

    @Test
    @DisplayName("未知模式与空值都回退温柔模式")
    void unknownModeFallsBack() {
        assertEquals(PersonaInstructionService.GENTLE_INSTRUCTION, service.instructionOf("HARD"));
        assertEquals(PersonaInstructionService.GENTLE_INSTRUCTION, service.instructionOf(null));
    }

    @Test
    @DisplayName("三种模式指令互不相同")
    void instructionsDiffer() {
        assertTrue(!PersonaInstructionService.SCHOLAR_INSTRUCTION
                .equals(PersonaInstructionService.GENTLE_INSTRUCTION));
        assertTrue(!PersonaInstructionService.GENTLE_INSTRUCTION
                .equals(PersonaInstructionService.STRICT_INSTRUCTION));
    }

    @Test
    @DisplayName("按用户读取设置后拼上共同安全约束")
    void instructionForUserAppendsSafety() {
        UserPersonaSetting row = new UserPersonaSetting();
        row.setPersonaMode("STRICT");
        when(mapper.selectByUserId(USER_ID)).thenReturn(row);

        String text = service.instructionFor(USER_ID);

        assertTrue(text.startsWith("当前为严管模式"));
        assertTrue(text.contains(PersonaInstructionService.SAFETY_INSTRUCTION));
    }

    @Test
    @DisplayName("没有设置记录时使用温柔模式并带上安全约束")
    void instructionForUserWithoutRowUsesGentle() {
        when(mapper.selectByUserId(USER_ID)).thenReturn(null);

        String text = service.instructionFor(USER_ID);

        assertTrue(text.startsWith("当前为温柔模式"));
        assertTrue(text.contains("自伤"), "必须包含危机处理安全约束");
    }

    @Test
    @DisplayName("读取设置抛异常时回退温柔模式，不向上抛")
    void fallsBackWhenSettingsFail() {
        when(mapper.selectByUserId(USER_ID)).thenThrow(new IllegalStateException("db down"));

        String text = service.instructionFor(USER_ID);

        assertTrue(text.startsWith(PersonaInstructionService.GENTLE_INSTRUCTION));
    }
}