package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsDTO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import com.group4.kaoyan.modules.persona.entity.UserPersonaSetting;
import com.group4.kaoyan.modules.persona.mapper.PersonaSettingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 设置接口契约测试：默认值、开关持久化、非法值 400。
 */
@DisplayName("数字人设置 Service")
class PersonaSettingsServiceTest {

    private static final long USER_ID = 2L;

    private PersonaSettingMapper mapper;
    private PersonaSettingsService service;

    @BeforeEach
    void setUp() {
        mapper = mock(PersonaSettingMapper.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-09T02:00:00Z"), ZoneId.of("Asia/Shanghai"));
        service = new PersonaSettingsService(mapper, clock);
    }

    @Test
    @DisplayName("没有设置记录时返回温柔模式默认值，且不落库")
    void returnsDefaultsWithoutRow() {
        when(mapper.selectByUserId(USER_ID)).thenReturn(null);

        PersonaSettingsVO vo = service.getSettings(USER_ID);

        assertEquals("GENTLE", vo.mode());
        assertEquals(Boolean.TRUE, vo.voiceEnabled());
        assertEquals(Boolean.TRUE, vo.autoRead());
        assertEquals(Boolean.TRUE, vo.autoMoveEnabled(), "没有记录时 autoMoveEnabled 必须默认 true");
        assertEquals(0, new BigDecimal("0.95").compareTo(vo.speechRate()));
        assertEquals("DEFAULT", vo.avatarStyle());
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("保存 autoMoveEnabled=false 后再次读取仍为 false")
    void persistsFalseAutoMove() {
        when(mapper.selectByUserId(USER_ID)).thenReturn(null);

        service.saveSettings(USER_ID, new PersonaSettingsDTO(
                null, null, null, Boolean.FALSE, null, null));

        ArgumentCaptor<UserPersonaSetting> captor = ArgumentCaptor.forClass(UserPersonaSetting.class);
        verify(mapper).insert(captor.capture());
        UserPersonaSetting inserted = captor.getValue();
        assertEquals(0, inserted.getAutoMoveEnabled());

        when(mapper.selectByUserId(USER_ID)).thenReturn(inserted);
        assertEquals(Boolean.FALSE, service.getSettings(USER_ID).autoMoveEnabled());
    }

    @Test
    @DisplayName("已有记录时只改模式，其他开关保持原值")
    void partialUpdateKeepsOtherFields() {
        UserPersonaSetting row = new UserPersonaSetting();
        row.setId(9L);
        row.setUserId(USER_ID);
        row.setPersonaMode("GENTLE");
        row.setVoiceEnabled(1);
        row.setAutoRead(0);
        row.setAutoMoveEnabled(0);
        row.setSpeechRate(new BigDecimal("0.80"));
        row.setAvatarStyle("DEFAULT");
        when(mapper.selectByUserId(USER_ID)).thenReturn(row);

        PersonaSettingsVO vo = service.saveSettings(USER_ID, new PersonaSettingsDTO(
                "STRICT", null, null, null, null, null));

        assertEquals("STRICT", vo.mode());
        assertEquals(Boolean.FALSE, vo.autoRead());
        assertEquals(Boolean.FALSE, vo.autoMoveEnabled());
        assertEquals(0, new BigDecimal("0.80").compareTo(vo.speechRate()));
        verify(mapper).updateByUserId(row);
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("非法模式返回 400")
    void rejectsUnknownMode() {
        when(mapper.selectByUserId(anyLong())).thenReturn(null);
        BizException e = assertThrows(BizException.class, () -> service.saveSettings(USER_ID,
                new PersonaSettingsDTO("HARD", null, null, null, null, null)));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("语速超出 0.70～1.30 返回 400")
    void rejectsSpeechRateOutOfRange() {
        when(mapper.selectByUserId(anyLong())).thenReturn(null);
        BizException low = assertThrows(BizException.class, () -> service.saveSettings(USER_ID,
                new PersonaSettingsDTO(null, null, null, null, new BigDecimal("0.50"), null)));
        assertEquals(ErrorCode.PARAM_INVALID, low.getCode());

        BizException high = assertThrows(BizException.class, () -> service.saveSettings(USER_ID,
                new PersonaSettingsDTO(null, null, null, null, new BigDecimal("1.80"), null)));
        assertEquals(ErrorCode.PARAM_INVALID, high.getCode());
    }

    @Test
    @DisplayName("MVP 阶段只允许 DEFAULT 样式，其余返回 400")
    void rejectsUnsupportedAvatarStyle() {
        when(mapper.selectByUserId(anyLong())).thenReturn(null);
        BizException e = assertThrows(BizException.class, () -> service.saveSettings(USER_ID,
                new PersonaSettingsDTO(null, null, null, null, null, "ANIME")));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("空请求体按默认值建行，不抛异常")
    void emptyBodyCreatesDefaultRow() {
        when(mapper.selectByUserId(USER_ID)).thenReturn(null);
        PersonaSettingsVO vo = service.saveSettings(USER_ID, null);
        assertEquals("GENTLE", vo.mode());
        assertTrue(vo.autoMoveEnabled());
    }
}