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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 数字人 Service：配置读写、伴学概览、每日打卡、问候语生成。
 *
 * <p>配置表不预插行，首次修改才落库；连续打卡天数不落库，按日期序列实时计算；
 * 打卡日期取服务端时钟，客户端只提交时长。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonaService {

    /** 学霸型：节奏紧、目标导向 */
    public static final String MODE_SCHOLAR = "scholar";
    /** 温和型：鼓励为主 */
    public static final String MODE_GENTLE = "gentle";
    /** 严格型：督学、催进度 */
    public static final String MODE_STRICT = "strict";

    private static final String DEFAULT_MODE = MODE_SCHOLAR;
    private static final String DEFAULT_AVATAR_KEY = "avatar_01";
    private static final Set<String> SUPPORTED_MODES =
            Set.of(MODE_SCHOLAR, MODE_GENTLE, MODE_STRICT);

    private static final int MAX_AVATAR_KEY_LENGTH = 64;
    private static final int MAX_STUDY_DURATION = 1440;

    /** 连续天数的回溯窗口，覆盖一年，足够识别「连续一年以上」，也限制单次查询行数。 */
    private static final int STREAK_LOOKBACK_DAYS = 400;

    private final PersonaSettingMapper settingMapper;
    private final PersonaCheckinMapper checkinMapper;
    private final Clock studyClock;

    // ==================== 配置 ====================

    @Transactional(readOnly = true)
    public PersonaSettingsVO getSettings(Long userId) {
        PersonaSetting setting = settingMapper.selectByUserId(userId);
        return setting == null ? toDefaultSettings() : toSettingsVO(setting);
    }

    /**
     * 修改配置。空字段表示沿用原值，因此前端只切换语音开关时可以只提交
     * voice_enabled，不会把模式与形象重置成默认。
     */
    @Transactional
    public PersonaSettingsVO updateSettings(Long userId, PersonaSettingsUpdateRequest req) {
        if (req == null) {
            throw new BizException("配置参数不能为空");
        }
        String mode = normalizeMode(req.personaMode());
        String avatarKey = normalizeAvatarKey(req.avatarKey());
        Integer voiceEnabled = normalizeVoice(req.voiceEnabled());

        LocalDateTime now = LocalDateTime.now(studyClock);
        PersonaSetting current = settingMapper.selectByUserId(userId);

        PersonaSetting merged = new PersonaSetting();
        merged.setUserId(userId);
        merged.setPersonaMode(mode != null ? mode
                : current != null ? current.getPersonaMode() : DEFAULT_MODE);
        merged.setAvatarKey(avatarKey != null ? avatarKey
                : current != null ? current.getAvatarKey() : DEFAULT_AVATAR_KEY);
        merged.setVoiceEnabled(voiceEnabled != null ? voiceEnabled
                : current != null ? current.getVoiceEnabled() : 1);
        merged.setUpdateTime(now);

        if (current == null) {
            merged.setCreateTime(now);
            try {
                settingMapper.insert(merged);
            } catch (DuplicateKeyException e) {
                // 同一用户并发首次保存，唯一键兜住，改为更新已存在的那一行
                settingMapper.updateByUserId(merged);
            }
        } else {
            settingMapper.updateByUserId(merged);
        }
        return toSettingsVO(merged);
    }

    // ==================== 概览 ====================

    @Transactional(readOnly = true)
    public PersonaOverviewVO overview(Long userId) {
        LocalDate today = LocalDate.now(studyClock);
        PersonaSetting setting = settingMapper.selectByUserId(userId);
        List<PersonaCheckin> recent = checkinMapper.selectSince(userId, today.minusDays(STREAK_LOOKBACK_DAYS));

        Set<LocalDate> dates = new HashSet<>();
        int todayDuration = 0;
        YearMonth thisMonth = YearMonth.from(today);
        int monthDays = 0;
        for (PersonaCheckin checkin : recent) {
            LocalDate date = checkin.getCheckinDate();
            dates.add(date);
            if (today.equals(date)) {
                todayDuration = checkin.getStudyDuration() == null ? 0 : checkin.getStudyDuration();
            }
            if (YearMonth.from(date).equals(thisMonth)) {
                monthDays++;
            }
        }

        return new PersonaOverviewVO(
                setting == null ? DEFAULT_MODE : setting.getPersonaMode(),
                setting == null ? DEFAULT_AVATAR_KEY : setting.getAvatarKey(),
                setting == null || !Integer.valueOf(0).equals(setting.getVoiceEnabled()),
                calcContinuous(dates, today),
                checkinMapper.countByUser(userId),
                monthDays,
                dates.contains(today),
                todayDuration);
    }

    // ==================== 问候 ====================

    @Transactional(readOnly = true)
    public PersonaGreetingVO greeting(Long userId) {
        LocalDate today = LocalDate.now(studyClock);
        PersonaSetting setting = settingMapper.selectByUserId(userId);
        String mode = setting == null ? DEFAULT_MODE : setting.getPersonaMode();
        if (!SUPPORTED_MODES.contains(mode)) {
            mode = DEFAULT_MODE;
        }

        List<PersonaCheckin> recent = checkinMapper.selectSince(userId, today.minusDays(STREAK_LOOKBACK_DAYS));
        Set<LocalDate> dates = new HashSet<>();
        for (PersonaCheckin checkin : recent) {
            dates.add(checkin.getCheckinDate());
        }
        boolean todayCheckedIn = dates.contains(today);
        int continuousDays = calcContinuous(dates, today);

        String greeting = buildGreeting(mode, LocalDateTime.now(studyClock).getHour(),
                todayCheckedIn, continuousDays);
        return new PersonaGreetingVO(greeting, mode, continuousDays, todayCheckedIn);
    }

    // ==================== 打卡 ====================

    @Transactional
    public PersonaCheckinResultVO checkin(Long userId, PersonaCheckinRequest req) {
        int duration = req == null || req.studyDuration() == null ? 0 : req.studyDuration();
        if (duration < 0 || duration > MAX_STUDY_DURATION) {
            throw new BizException("学习时长必须在 0～" + MAX_STUDY_DURATION + " 分钟之间");
        }

        LocalDate today = LocalDate.now(studyClock);
        if (checkinMapper.selectByUserAndDate(userId, today) != null) {
            throw new BizException(409, "今天已经打过卡了");
        }

        PersonaCheckin checkin = new PersonaCheckin();
        checkin.setUserId(userId);
        checkin.setCheckinDate(today);
        checkin.setStudyDuration(duration);
        checkin.setCheckinTime(LocalDateTime.now(studyClock));
        try {
            checkinMapper.insert(checkin);
        } catch (DuplicateKeyException e) {
            // 并发重复提交，唯一键 uk_persona_checkin_user_date 拦下
            throw new BizException(409, "今天已经打过卡了");
        }

        List<PersonaCheckin> recent = checkinMapper.selectSince(userId, today.minusDays(STREAK_LOOKBACK_DAYS));
        Set<LocalDate> dates = new HashSet<>();
        for (PersonaCheckin item : recent) {
            dates.add(item.getCheckinDate());
        }
        dates.add(today);

        return new PersonaCheckinResultVO(
                today.toString(),
                calcContinuous(dates, today),
                checkinMapper.countByUser(userId),
                duration);
    }

    // ==================== 计算与校验 ====================

    /**
     * 从今天（今天未打卡时从昨天）往前逐日回溯，遇到空缺即停。
     *
     * <p>今天没打卡不算断签，连续天数按截至昨天计算，这样上午打开页面时
     * 不会看到「连续 0 天」而误以为记录丢了。</p>
     */
    static int calcContinuous(Set<LocalDate> checkedDates, LocalDate today) {
        if (checkedDates == null || checkedDates.isEmpty()) {
            return 0;
        }
        LocalDate cursor = checkedDates.contains(today) ? today : today.minusDays(1);
        int days = 0;
        while (checkedDates.contains(cursor)) {
            days++;
            cursor = cursor.minusDays(1);
        }
        return days;
    }

    /**
     * 按「时段 + 人设 + 打卡状态」拼问候语。纯函数，便于单测覆盖各分支。
     */
    static String buildGreeting(String mode, int hour, boolean todayCheckedIn, int continuousDays) {
        String base = switch (hour) {
            case 5, 6, 7, 8, 9, 10 -> switch (mode) {
                case MODE_GENTLE -> "早上好，先喝口水，再挑一件最想做的事开始。";
                case MODE_STRICT -> "早上好。昨天没完成的那道题，今天先清掉它。";
                default -> "早上好，上午记忆最好，先把最难的那科啃下来。";
            };
            case 11, 12, 13 -> switch (mode) {
                case MODE_GENTLE -> "中午好，吃完稍微歇一会儿，不急着赶进度。";
                case MODE_STRICT -> "中午了。上午的计划完成了多少？没做完就补上。";
                default -> "中午好，趁午休过一遍上午的错题，效率最高。";
            };
            case 14, 15, 16, 17 -> switch (mode) {
                case MODE_GENTLE -> "下午好，状态一般也没关系，做二十分钟就算赢。";
                case MODE_STRICT -> "下午了，别磨蹭，按计划把这一段推完。";
                default -> "下午好，这段时间适合刷题，先把今天的任务清一半。";
            };
            default -> switch (mode) {
                case MODE_GENTLE -> "晚上好，今天辛苦了，回顾一下就可以休息。";
                case MODE_STRICT -> "晚上了，今天的任务没完成就现在补，别拖到明天。";
                default -> "晚上好，睡前复盘今天的错题，明天起点更高。";
            };
        };

        String state = todayCheckedIn
                ? (continuousDays > 1
                        ? "今天已打卡，已连续 " + continuousDays + " 天，保持住。"
                        : "今天已打卡，明天接着来。")
                : "今天还没打卡，收个尾吧。";
        return base + state;
    }

    private static String normalizeMode(String raw) {
        if (raw == null) {
            return null;
        }
        String mode = raw.trim().toLowerCase();
        if (mode.isEmpty()) {
            throw new BizException("persona_mode 不能为空字符串");
        }
        if (!SUPPORTED_MODES.contains(mode)) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "persona_mode 只能是 scholar、gentle、strict");
        }
        return mode;
    }

    private static String normalizeAvatarKey(String raw) {
        if (raw == null) {
            return null;
        }
        String key = raw.trim();
        if (key.isEmpty()) {
            throw new BizException("avatar_key 不能为空字符串");
        }
        if (key.length() > MAX_AVATAR_KEY_LENGTH) {
            throw new BizException("avatar_key 不能超过 " + MAX_AVATAR_KEY_LENGTH + " 个字符");
        }
        return key;
    }

    private static Integer normalizeVoice(Boolean raw) {
        return raw == null ? null : (raw ? 1 : 0);
    }

    private PersonaSettingsVO toDefaultSettings() {
        return new PersonaSettingsVO(DEFAULT_MODE, DEFAULT_AVATAR_KEY, true, null, null);
    }

    private PersonaSettingsVO toSettingsVO(PersonaSetting setting) {
        return new PersonaSettingsVO(
                setting.getPersonaMode() == null ? DEFAULT_MODE : setting.getPersonaMode(),
                setting.getAvatarKey() == null ? DEFAULT_AVATAR_KEY : setting.getAvatarKey(),
                !Integer.valueOf(0).equals(setting.getVoiceEnabled()),
                toOffset(setting.getCreateTime()),
                toOffset(setting.getUpdateTime()));
    }

    private OffsetDateTime toOffset(LocalDateTime time) {
        return time == null ? null : time.atZone(studyClock.getZone()).toOffsetDateTime();
    }
}