package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.persona.dto.CheckinResultVO;
import com.group4.kaoyan.modules.persona.dto.CheckinStatsVO;
import com.group4.kaoyan.modules.persona.dto.CheckinVO;
import com.group4.kaoyan.modules.persona.dto.CheckinWriteRequest;
import com.group4.kaoyan.modules.persona.entity.StudyCheckin;
import com.group4.kaoyan.modules.persona.mapper.StudyCheckinMapper;
import com.group4.kaoyan.modules.studyplan.dto.StudyPlanVO;
import com.group4.kaoyan.modules.studyplan.dto.TodayStudySummary;
import com.group4.kaoyan.modules.studyplan.service.StudyPlanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 打卡 Service。契约 §4.5、§4.6、§8.2。
 *
 * <p>同一用户同一天只保留一行，重复提交是更新不是新增。
 * 连续天数按"最近 92 天打卡日期"实时推算，今天未打卡但昨天有记录时不清零。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonaCheckinService {

    public static final Set<String> SUPPORTED_MOODS = Set.of("GREAT", "GOOD", "NORMAL", "LOW");
    public static final String DEFAULT_MOOD = "NORMAL";

    private static final int MAX_STUDY_MINUTES = 1440;
    private static final int NOTE_MAX_LENGTH = 200;
    /** 连续天数只往前看 92 天，和日历接口的最大范围一致。 */
    private static final int STREAK_LOOKBACK_DAYS = 92;
    private static final int DEFAULT_RANGE_DAYS = 30;
    private static final int MAX_RANGE_DAYS = 92;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final StudyCheckinMapper studyCheckinMapper;
    private final StudyPlanService studyPlanService;
    private final Clock studyClock;

    /**
     * 今日打卡：存在则更新，不存在则新增。返回值带最新连续天数与鼓励语。
     */
    @Transactional(rollbackFor = Exception.class)
    public CheckinResultVO checkinToday(Long userId, CheckinWriteRequest request) {
        CheckinWriteRequest body = request == null
                ? new CheckinWriteRequest(null, null, null) : request;

        LocalDate today = LocalDate.now(studyClock);
        int studyMinutes = resolveStudyMinutes(userId, body.studyMinutes());
        String mood = resolveMood(body.mood());
        String note = resolveNote(body.note());

        List<LocalDate> recentDates = studyCheckinMapper.selectDatesBetween(
                userId, today.minusDays(STREAK_LOOKBACK_DAYS - 1L), today);
        int streakDays = countStreakIncludingDay(recentDates, today);

        StudyCheckin row = studyCheckinMapper.selectByUserAndDate(userId, today);
        LocalDateTime now = LocalDateTime.now(studyClock);
        if (row == null) {
            row = new StudyCheckin();
            row.setUserId(userId);
            row.setCheckinDate(today);
            row.setCreateTime(now);
            row.setStudyMinutes(studyMinutes);
            row.setMood(mood);
            row.setNote(note);
            row.setCurrentStreakDays(streakDays);
            row.setUpdateTime(now);
            try {
                studyCheckinMapper.insert(row);
            } catch (DuplicateKeyException e) {
                // 并发重复提交：唯一索引兜住，退化成更新
                StudyCheckin concurrent = studyCheckinMapper.selectByUserAndDate(userId, today);
                if (concurrent == null) {
                    throw e;
                }
                log.info("并发打卡，转为更新 userId={} date={}", userId, today);
                applyUpdate(concurrent, studyMinutes, mood, note, streakDays, now);
                return toResult(concurrent);
            }
        } else {
            applyUpdate(row, studyMinutes, mood, note, streakDays, now);
        }
        return toResult(row);
    }

    /**
     * 打卡日历。不传参数默认最近 30 天，最长 92 天，from 不能晚于 to。
     */
    public List<CheckinVO> calendar(Long userId, LocalDate from, LocalDate to) {
        LocalDate end = to == null ? LocalDate.now(studyClock) : to;
        LocalDate start = from == null ? end.minusDays(DEFAULT_RANGE_DAYS - 1L) : from;
        if (start.isAfter(end)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始日期不能晚于结束日期");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "查询范围不能超过 " + MAX_RANGE_DAYS + " 天");
        }
        return studyCheckinMapper.selectBetween(userId, start, end).stream()
                .map(this::toVO)
                .toList();
    }

    /** 指定日期是否已打卡。 */
    public boolean isCheckedIn(Long userId, LocalDate date) {
        return studyCheckinMapper.selectByUserAndDate(userId, date) != null;
    }

    /**
     * 当前连续天数：今天已打卡从今天起算；今天没有但昨天有，从昨天起算；都没有为 0。
     */
    public int currentStreak(Long userId, LocalDate today) {
        List<LocalDate> dates = studyCheckinMapper.selectDatesBetween(
                userId, today.minusDays(STREAK_LOOKBACK_DAYS - 1L), today);
        Set<LocalDate> dateSet = new HashSet<>(dates);
        LocalDate anchor;
        if (dateSet.contains(today)) {
            anchor = today;
        } else if (dateSet.contains(today.minusDays(1))) {
            anchor = today.minusDays(1);
        } else {
            return 0;
        }
        int count = 0;
        LocalDate cursor = anchor;
        while (dateSet.contains(cursor)) {
            count++;
            cursor = cursor.minusDays(1);
        }
        return count;
    }

    /** overview 一次性需要的三项打卡统计。 */
    public CheckinStatsVO stats(Long userId, LocalDate today) {
        boolean todayCheckedIn = isCheckedIn(userId, today);
        LocalDate monday = today.with(DayOfWeek.MONDAY);
        int weekCount = studyCheckinMapper.selectDatesBetween(userId, monday, today).size();
        return new CheckinStatsVO(todayCheckedIn, currentStreak(userId, today), weekCount);
    }

    private int countStreakIncludingDay(List<LocalDate> recentDates, LocalDate day) {
        Set<LocalDate> dateSet = new HashSet<>(recentDates);
        int count = 0;
        LocalDate cursor = day;
        while (dateSet.contains(cursor) || cursor.equals(day)) {
            count++;
            cursor = cursor.minusDays(1);
        }
        return count;
    }

    private void applyUpdate(StudyCheckin row, int studyMinutes, String mood, String note,
                             int streakDays, LocalDateTime now) {
        row.setStudyMinutes(studyMinutes);
        row.setMood(mood);
        row.setNote(note);
        row.setCurrentStreakDays(streakDays);
        row.setUpdateTime(now);
        studyCheckinMapper.updateById(row);
    }

    private int resolveStudyMinutes(Long userId, Integer requested) {
        if (requested == null) {
            StudyPlanVO plan = studyPlanService.today(userId);
            TodayStudySummary summary = plan == null ? null : plan.summary();
            return summary == null ? 0 : summary.studyMinutes();
        }
        if (requested < 0 || requested > MAX_STUDY_MINUTES) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "学习分钟数必须在 0 到 " + MAX_STUDY_MINUTES + " 之间");
        }
        return requested;
    }

    private String resolveMood(String mood) {
        if (mood == null || mood.isBlank()) {
            return DEFAULT_MOOD;
        }
        String normalized = mood.trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_MOODS.contains(normalized)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "心情只能是 GREAT、GOOD、NORMAL 或 LOW");
        }
        return normalized;
    }

    private String resolveNote(String note) {
        if (note == null) {
            return null;
        }
        String trimmed = note.trim();
        if (trimmed.length() > NOTE_MAX_LENGTH) {
            throw new BizException(ErrorCode.PARAM_INVALID, "备注不能超过 " + NOTE_MAX_LENGTH + " 字");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private CheckinResultVO toResult(StudyCheckin row) {
        int streak = row.getCurrentStreakDays() == null ? 1 : row.getCurrentStreakDays();
        return new CheckinResultVO(
                row.getCheckinDate() == null ? null : row.getCheckinDate().format(DATE_FORMAT),
                Boolean.TRUE,
                row.getStudyMinutes(),
                row.getMood(),
                streak,
                encouragement(streak));
    }

    private CheckinVO toVO(StudyCheckin row) {
        return new CheckinVO(
                row.getCheckinDate() == null ? null : row.getCheckinDate().format(DATE_FORMAT),
                row.getStudyMinutes(),
                row.getMood(),
                row.getNote(),
                row.getCurrentStreakDays());
    }

    /** 鼓励语按连续天数分档，模板固定，不调模型。 */
    private String encouragement(int streak) {
        if (streak >= 7) {
            return "连续 " + streak + " 天完成打卡，节奏已经很稳，记得留出休息时间。";
        }
        if (streak >= 3) {
            return "连续 " + streak + " 天完成打卡，保持节奏比一次学很久更重要。";
        }
        if (streak == 2) {
            return "连续 2 天完成打卡，明天再补一天就是稳定的小习惯了。";
        }
        return "今天完成第 1 次打卡，明天同一时间再来一次。";
    }
}