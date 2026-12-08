package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.persona.dto.PersonaCheckinRequest;
import com.group4.kaoyan.modules.persona.dto.PersonaCheckinResultVO;
import com.group4.kaoyan.modules.persona.dto.PersonaGreetingVO;
import com.group4.kaoyan.modules.persona.dto.PersonaOverviewVO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsUpdateRequest;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import com.group4.kaoyan.modules.persona.entity.PersonaCheckin;
import com.group4.kaoyan.modules.persona.entity.PersonaSetting;
import com.group4.kaoyan.modules.persona.mapper.PersonaCheckinMapper;
import com.group4.kaoyan.modules.persona.mapper.PersonaSettingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 数字人 Service 单元测试。全部为 Mockito 纯单测，不启动 Spring、不连数据库。
 *
 * <p>固定时钟为 2026-12-08 10:00（Asia/Shanghai），因此「今天」恒为 12-08，
 * 连续天数与问候时段的断言都不受运行时间影响。</p>
 */
@DisplayName("数字人 Service")
class PersonaServiceTest {

    private static final Long USER_ID = 10001L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 10, 0);

    private PersonaSettingMapper settingMapper;
    private PersonaCheckinMapper checkinMapper;
    private PersonaService service;

    @BeforeEach
    void setUp() {
        settingMapper = mock(PersonaSettingMapper.class);
        checkinMapper = mock(PersonaCheckinMapper.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new PersonaService(settingMapper, checkinMapper, clock);
    }

    // ==================== 配置 ====================

    @Test
    @DisplayName("从未配置过：返回默认值且不查打卡")
    void getSettingsReturnsDefaultsWithoutRow() {
        when(settingMapper.selectByUserId(USER_ID)).thenReturn(null);

        PersonaSettingsVO vo = service.getSettings(USER_ID);

        assertEquals(PersonaService.MODE_SCHOLAR, vo.personaMode());
        assertEquals("avatar_01", vo.avatarKey());
        assertTrue(vo.voiceEnabled());
        assertNull(vo.createTime());
    }

    @Test
    @DisplayName("已有配置：原样回显，语音关闭要体现为 false")
    void getSettingsReturnsStoredValues() {
        when(settingMapper.selectByUserId(USER_ID))
                .thenReturn(setting("gentle", "avatar_03", 0, NOW.minusDays(3)));

        PersonaSettingsVO vo = service.getSettings(USER_ID);

        assertEquals("gentle", vo.personaMode());
        assertEquals("avatar_03", vo.avatarKey());
        assertFalse(vo.voiceEnabled());
        assertEquals(OffsetOf(NOW.minusDays(3)), vo.updateTime());
    }

    @Test
    @DisplayName("首次修改：插入一行，未传的字段用默认值")
    void updateSettingsInsertsOnFirstWrite() {
        when(settingMapper.selectByUserId(USER_ID)).thenReturn(null);

        PersonaSettingsVO vo = service.updateSettings(USER_ID,
                new PersonaSettingsUpdateRequest("gentle", null, null));

        ArgumentCaptor<PersonaSetting> captor = ArgumentCaptor.forClass(PersonaSetting.class);
        verify(settingMapper).insert(captor.capture());
        verify(settingMapper, never()).updateByUserId(any());

        PersonaSetting saved = captor.getValue();
        assertEquals("gentle", saved.getPersonaMode());
        assertEquals("avatar_01", saved.getAvatarKey());
        assertEquals(1, saved.getVoiceEnabled());
        assertEquals(NOW, saved.getCreateTime());
        assertEquals("gentle", vo.personaMode());
    }

    @Test
    @DisplayName("只切语音开关：模式与形象保持原值")
    void updateSettingsKeepsUntouchedFields() {
        when(settingMapper.selectByUserId(USER_ID))
                .thenReturn(setting("strict", "avatar_07", 1, NOW.minusDays(10)));

        service.updateSettings(USER_ID, new PersonaSettingsUpdateRequest(null, null, false));

        ArgumentCaptor<PersonaSetting> captor = ArgumentCaptor.forClass(PersonaSetting.class);
        verify(settingMapper).updateByUserId(captor.capture());
        verify(settingMapper, never()).insert(any());

        PersonaSetting saved = captor.getValue();
        assertEquals("strict", saved.getPersonaMode());
        assertEquals("avatar_07", saved.getAvatarKey());
        assertEquals(0, saved.getVoiceEnabled());
    }

    @Test
    @DisplayName("首次保存撞上并发插入：唯一键异常后改为更新")
    void updateSettingsFallsBackToUpdateOnDuplicate() {
        when(settingMapper.selectByUserId(USER_ID)).thenReturn(null);
        when(settingMapper.insert(any())).thenThrow(new DuplicateKeyException("uk_persona_setting_user"));

        service.updateSettings(USER_ID, new PersonaSettingsUpdateRequest("scholar", null, null));

        verify(settingMapper).updateByUserId(any());
    }

    @Test
    @DisplayName("非法人设被参数校验拦下")
    void updateSettingsRejectsUnknownMode() {
        BizException ex = assertThrows(BizException.class, () ->
                service.updateSettings(USER_ID, new PersonaSettingsUpdateRequest("DEFAULT", null, null)));

        assertEquals(ErrorCode.PARAM_INVALID, ex.getCode());
        verify(settingMapper, never()).insert(any());
    }

    @Test
    @DisplayName("形象标识超长被拒")
    void updateSettingsRejectsTooLongAvatarKey() {
        BizException ex = assertThrows(BizException.class, () ->
                service.updateSettings(USER_ID,
                        new PersonaSettingsUpdateRequest(null, "a".repeat(65), null)));

        assertEquals(ErrorCode.PARAM_INVALID, ex.getCode());
    }

    // ==================== 概览 ====================

    @Test
    @DisplayName("概览：连续 3 天、本月 4 天、今日时长 90")
    void overviewAggregatesCheckins() {
        when(settingMapper.selectByUserId(USER_ID)).thenReturn(setting("gentle", "avatar_02", 1, NOW));
        when(checkinMapper.selectSince(anyLong(), any())).thenReturn(List.of(
                checkin(TODAY, 90),
                checkin(TODAY.minusDays(1), 30),
                checkin(TODAY.minusDays(2), 45),
                checkin(TODAY.minusDays(4), 20)));
        when(checkinMapper.countByUser(USER_ID)).thenReturn(20);

        PersonaOverviewVO vo = service.overview(USER_ID);

        assertEquals(3, vo.continuousDays());
        assertEquals(4, vo.monthCheckinDays());
        assertEquals(20, vo.totalCheckinDays());
        assertTrue(vo.todayCheckedIn());
        assertEquals(90, vo.todayStudyDuration());
        assertEquals("gentle", vo.personaMode());
    }

    @Test
    @DisplayName("概览：无任何打卡记录时全为 0，不报空指针")
    void overviewHandlesEmptyHistory() {
        when(settingMapper.selectByUserId(USER_ID)).thenReturn(null);
        when(checkinMapper.selectSince(anyLong(), any())).thenReturn(Collections.emptyList());
        when(checkinMapper.countByUser(USER_ID)).thenReturn(0);

        PersonaOverviewVO vo = service.overview(USER_ID);

        assertEquals(0, vo.continuousDays());
        assertEquals(0, vo.monthCheckinDays());
        assertFalse(vo.todayCheckedIn());
        assertEquals(PersonaService.MODE_SCHOLAR, vo.personaMode());
    }

    // ==================== 问候 ====================

    @Test
    @DisplayName("问候：上午 + 未打卡，提示补打卡")
    void greetingRemindsWhenNotCheckedIn() {
        when(settingMapper.selectByUserId(USER_ID)).thenReturn(setting("strict", "avatar_01", 1, NOW));
        when(checkinMapper.selectSince(anyLong(), any())).thenReturn(List.of(checkin(TODAY.minusDays(1), 30)));

        PersonaGreetingVO vo = service.greeting(USER_ID);

        assertTrue(vo.greeting().contains("还没打卡"));
        assertEquals(1, vo.continuousDays());
        assertFalse(vo.todayCheckedIn());
        assertEquals("strict", vo.personaMode());
    }

    @Test
    @DisplayName("问候：已打卡连续 3 天时带上天数")
    void greetingMentionsStreakWhenCheckedIn() {
        when(settingMapper.selectByUserId(USER_ID)).thenReturn(null);
        when(checkinMapper.selectSince(anyLong(), any())).thenReturn(List.of(
                checkin(TODAY, 30),
                checkin(TODAY.minusDays(1), 30),
                checkin(TODAY.minusDays(2), 30)));

        PersonaGreetingVO vo = service.greeting(USER_ID);

        assertTrue(vo.greeting().contains("连续 3 天"));
        assertTrue(vo.todayCheckedIn());
    }

    // ==================== 打卡 ====================

    @Test
    @DisplayName("打卡成功：写入当天记录并返回连续天数")
    void checkinCreatesTodayRecord() {
        when(checkinMapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(null);
        when(checkinMapper.selectSince(anyLong(), any())).thenReturn(List.of(
                checkin(TODAY, 120),
                checkin(TODAY.minusDays(1), 60)));
        when(checkinMapper.countByUser(USER_ID)).thenReturn(7);

        PersonaCheckinResultVO vo = service.checkin(USER_ID, new PersonaCheckinRequest(120));

        ArgumentCaptor<PersonaCheckin> captor = ArgumentCaptor.forClass(PersonaCheckin.class);
        verify(checkinMapper).insert(captor.capture());
        assertEquals(TODAY, captor.getValue().getCheckinDate());
        assertEquals(120, captor.getValue().getStudyDuration());
        assertEquals(NOW, captor.getValue().getCheckinTime());

        assertEquals("2026-12-08", vo.checkinDate());
        assertEquals(2, vo.continuousDays());
        assertEquals(7, vo.totalCheckinDays());
    }

    @Test
    @DisplayName("重复打卡：返回 409，不再插入")
    void checkinRejectsDuplicate() {
        when(checkinMapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(checkin(TODAY, 60));

        BizException ex = assertThrows(BizException.class,
                () -> service.checkin(USER_ID, new PersonaCheckinRequest(60)));

        assertEquals(409, ex.getCode());
        verify(checkinMapper, never()).insert(any());
    }

    @Test
    @DisplayName("并发重复提交：唯一键异常转 409")
    void checkinTranslatesDuplicateKey() {
        when(checkinMapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(null);
        when(checkinMapper.insert(any())).thenThrow(new DuplicateKeyException("uk_persona_checkin_user_date"));

        BizException ex = assertThrows(BizException.class,
                () -> service.checkin(USER_ID, new PersonaCheckinRequest(30)));

        assertEquals(409, ex.getCode());
    }

    @Test
    @DisplayName("时长越界被拒，且未触发查询")
    void checkinRejectsInvalidDuration() {
        BizException ex = assertThrows(BizException.class,
                () -> service.checkin(USER_ID, new PersonaCheckinRequest(1441)));

        assertEquals(ErrorCode.PARAM_INVALID, ex.getCode());
        verify(checkinMapper, never()).insert(any());
    }

    @Test
    @DisplayName("请求体为空：按时长 0 打卡，不抛异常")
    void checkinAcceptsEmptyBody() {
        when(checkinMapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(null);
        when(checkinMapper.selectSince(anyLong(), any())).thenReturn(List.of(checkin(TODAY, 0)));
        when(checkinMapper.countByUser(USER_ID)).thenReturn(1);

        PersonaCheckinResultVO vo = service.checkin(USER_ID, null);

        assertEquals(0, vo.todayStudyDuration());
        assertEquals(1, vo.continuousDays());
    }

    // ==================== 连续天数算法 ====================

    @Test
    @DisplayName("连续天数：今天未打卡时按截至昨天计算，不算断签")
    void continuousFallsBackToYesterday() {
        Set<LocalDate> dates = Set.of(TODAY.minusDays(1), TODAY.minusDays(2), TODAY.minusDays(3));

        assertEquals(3, PersonaService.calcContinuous(dates, TODAY));
    }

    @Test
    @DisplayName("连续天数：中间断一天即从断点截止")
    void continuousStopsAtGap() {
        Set<LocalDate> dates = Set.of(TODAY, TODAY.minusDays(1), TODAY.minusDays(3));

        assertEquals(2, PersonaService.calcContinuous(dates, TODAY));
    }

    @Test
    @DisplayName("连续天数：空集合与历史断档都为 0")
    void continuousReturnsZeroWhenBroken() {
        assertEquals(0, PersonaService.calcContinuous(Collections.emptySet(), TODAY));
        assertEquals(0, PersonaService.calcContinuous(Set.of(TODAY.minusDays(5)), TODAY));
        assertEquals(0, PersonaService.calcContinuous(null, TODAY));
    }

    // ==================== 工具 ====================

    private static PersonaSetting setting(String mode, String avatarKey, int voice, LocalDateTime updateTime) {
        PersonaSetting setting = new PersonaSetting();
        setting.setUserId(USER_ID);
        setting.setPersonaMode(mode);
        setting.setAvatarKey(avatarKey);
        setting.setVoiceEnabled(voice);
        setting.setCreateTime(updateTime.minusDays(1));
        setting.setUpdateTime(updateTime);
        return setting;
    }

    private static PersonaCheckin checkin(LocalDate date, int duration) {
        PersonaCheckin checkin = new PersonaCheckin();
        checkin.setUserId(USER_ID);
        checkin.setCheckinDate(date);
        checkin.setStudyDuration(duration);
        return checkin;
    }

    private static java.time.OffsetDateTime OffsetOf(LocalDateTime time) {
        return time.atOffset(ZoneOffset.ofHours(8));
    }
}