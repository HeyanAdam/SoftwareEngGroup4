package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsDTO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import com.group4.kaoyan.modules.persona.entity.UserPersonaSetting;
import com.group4.kaoyan.modules.persona.mapper.PersonaSettingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

/**
 * 数字人设置 Service。契约 §4.2、§4.3、§8.1。
 *
 * <p>没有记录时返回默认值且不落库；保存走唯一索引 upsert，
 * 空字段沿用当前值，避免只改一个开关把其他字段清掉。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonaSettingsService {

    public static final String MODE_SCHOLAR = "SCHOLAR";
    public static final String MODE_GENTLE = "GENTLE";
    public static final String MODE_STRICT = "STRICT";

    /** 默认温柔模式，避免新用户第一次进入就被强压任务。 */
    public static final String DEFAULT_MODE = MODE_GENTLE;
    public static final String DEFAULT_AVATAR_STYLE = "DEFAULT";
    public static final BigDecimal DEFAULT_SPEECH_RATE = new BigDecimal("0.95");

    public static final Set<String> SUPPORTED_MODES = Set.of(MODE_SCHOLAR, MODE_GENTLE, MODE_STRICT);
    private static final BigDecimal MIN_SPEECH_RATE = new BigDecimal("0.70");
    private static final BigDecimal MAX_SPEECH_RATE = new BigDecimal("1.30");

    private final PersonaSettingMapper personaSettingMapper;
    private final Clock studyClock;

    /** 读取设置。没有记录返回默认值，不返回 404，也不插入。 */
    public PersonaSettingsVO getSettings(Long userId) {
        UserPersonaSetting row = personaSettingMapper.selectByUserId(userId);
        return row == null ? defaultSettings() : toVO(row);
    }

    /**
     * 保存设置。空字段沿用当前值；无记录时按默认值补齐后新增。
     */
    @Transactional(rollbackFor = Exception.class)
    public PersonaSettingsVO saveSettings(Long userId, PersonaSettingsDTO dto) {
        PersonaSettingsDTO request = dto == null
                ? new PersonaSettingsDTO(null, null, null, null, null, null) : dto;

        String mode = normalizeMode(request.mode());
        BigDecimal speechRate = validateSpeechRate(request.speechRate());
        String avatarStyle = normalizeAvatarStyle(request.avatarStyle());

        UserPersonaSetting row = personaSettingMapper.selectByUserId(userId);
        LocalDateTime now = LocalDateTime.now(studyClock);

        boolean creating = row == null;
        if (creating) {
            row = new UserPersonaSetting();
            row.setUserId(userId);
            row.setPersonaMode(DEFAULT_MODE);
            row.setVoiceEnabled(1);
            row.setAutoRead(1);
            row.setAutoMoveEnabled(1);
            row.setSpeechRate(DEFAULT_SPEECH_RATE);
            row.setAvatarStyle(DEFAULT_AVATAR_STYLE);
            row.setCreateTime(now);
        } else if (row.getPersonaMode() == null) {
            row.setPersonaMode(DEFAULT_MODE);
        }

        if (mode != null) {
            row.setPersonaMode(mode);
        }
        if (request.voiceEnabled() != null) {
            row.setVoiceEnabled(request.voiceEnabled() ? 1 : 0);
        }
        if (request.autoRead() != null) {
            row.setAutoRead(request.autoRead() ? 1 : 0);
        }
        if (request.autoMoveEnabled() != null) {
            row.setAutoMoveEnabled(request.autoMoveEnabled() ? 1 : 0);
        }
        if (speechRate != null) {
            row.setSpeechRate(speechRate);
        }
        if (avatarStyle != null) {
            row.setAvatarStyle(avatarStyle);
        }
        row.setUpdateTime(now);

        if (creating) {
            personaSettingMapper.insert(row);
            log.info("新增数字人设置 userId={} mode={}", userId, row.getPersonaMode());
        } else {
            personaSettingMapper.updateByUserId(row);
        }
        return toVO(row);
    }

    /** 默认设置视图，也被 overview 与兜底逻辑复用。 */
    public static PersonaSettingsVO defaultSettings() {
        return new PersonaSettingsVO(DEFAULT_MODE, Boolean.TRUE, Boolean.TRUE,
                Boolean.TRUE, DEFAULT_SPEECH_RATE, DEFAULT_AVATAR_STYLE);
    }

    private PersonaSettingsVO toVO(UserPersonaSetting row) {
        return new PersonaSettingsVO(
                row.getPersonaMode() == null ? DEFAULT_MODE : row.getPersonaMode(),
                toBoolean(row.getVoiceEnabled(), true),
                toBoolean(row.getAutoRead(), true),
                toBoolean(row.getAutoMoveEnabled(), true),
                row.getSpeechRate() == null ? DEFAULT_SPEECH_RATE : row.getSpeechRate().setScale(2, RoundingMode.HALF_UP),
                row.getAvatarStyle() == null ? DEFAULT_AVATAR_STYLE : row.getAvatarStyle());
    }

    private static Boolean toBoolean(Integer value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        return value != 0;
    }

    private String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return null;
        }
        String normalized = mode.trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_MODES.contains(normalized)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "模式只能是 SCHOLAR、GENTLE 或 STRICT");
        }
        return normalized;
    }

    private BigDecimal validateSpeechRate(BigDecimal speechRate) {
        if (speechRate == null) {
            return null;
        }
        if (speechRate.compareTo(MIN_SPEECH_RATE) < 0 || speechRate.compareTo(MAX_SPEECH_RATE) > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "语速必须在 0.70 到 1.30 之间");
        }
        return speechRate.setScale(2, RoundingMode.HALF_UP);
    }

    private String normalizeAvatarStyle(String avatarStyle) {
        if (avatarStyle == null || avatarStyle.isBlank()) {
            return null;
        }
        String normalized = avatarStyle.trim().toUpperCase(Locale.ROOT);
        if (!DEFAULT_AVATAR_STYLE.equals(normalized)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "暂无该样式，当前仅支持 DEFAULT");
        }
        return normalized;
    }
}