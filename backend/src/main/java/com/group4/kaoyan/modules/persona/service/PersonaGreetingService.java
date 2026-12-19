package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.modules.persona.dto.PersonaGreetingVO;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.util.Locale;

// [精读] 所属任务：AI 数字人（后端问候语生成）。
// [精读] 文件定位：纯模板函数、无状态无 IO，不调用大模型；输出 = 时段前缀（periodOf）+ 场景文案（bodyOf），同一输入永远同一句话。
// [精读] 场景判定顺序（命中即返回）：无任务 → 有逾期 → 全部完成 → 今日未打卡 → 已打卡仍在推进；每档再按模式 SCHOLAR/GENTLE/STRICT 分三套措辞。
// [精读] 易混：时段边界 05:00~11:59 早上好 / 12:00~17:59 下午好 / 18:00~22:59 晚上好 / 其余（23 点到次日 4 点）“今天也辛苦了”；未知或空 mode 一律回退 GENTLE。
// [精读] 边界：periodOf(time) 的 time 为 null 时退化为系统当前时间；前端 PersonaPage 还有一份 fallbackGreeting，后端不可用时前端兜底。
/**
 * 问候语 Service。契约 §8.3。
 *
 * <p>不使用大模型，模板固定：时段前缀 + 「无任务 / 有逾期 / 全部完成 / 未打卡」场景文案，
 * 同一状态刷新多少次都是同一句话。</p>
 *
 * <p>场景判定优先级：无任务 → 有逾期 → 全部完成 → 未打卡 → 打卡后仍在推进。
 * 逾期优先级高于"全部完成"没有意义（全部完成时不存在逾期），所以顺序不影响结果，
 * 但"未打卡"排在任务判定之后，避免已有逾期时只提示打卡。</p>
 */
@Service
public class PersonaGreetingService {

    private static final String PERIOD_MORNING = "早上好";
    private static final String PERIOD_AFTERNOON = "下午好";
    private static final String PERIOD_EVENING = "晚上好";
    private static final String PERIOD_LATE = "今天也辛苦了";

    public PersonaGreetingVO greeting(String mode, int todayTaskCount, int completedTaskCount,
                                      int overdueTaskCount, boolean todayCheckedIn, LocalTime time) {
        String period = periodOf(time);
        String body = bodyOf(mode, todayTaskCount, completedTaskCount, overdueTaskCount, todayCheckedIn);
        return new PersonaGreetingVO(period, period + "，" + body);
    }

    /** 05:00～11:59 早上好；12:00～17:59 下午好；18:00～22:59 晚上好；其余「今天也辛苦了」。 */
    public String periodOf(LocalTime time) {
        int hour = time == null ? LocalTime.now().getHour() : time.getHour();
        if (hour >= 5 && hour < 12) {
            return PERIOD_MORNING;
        }
        if (hour >= 12 && hour < 18) {
            return PERIOD_AFTERNOON;
        }
        if (hour >= 18 && hour < 23) {
            return PERIOD_EVENING;
        }
        return PERIOD_LATE;
    }

    private String bodyOf(String mode, int total, int completed, int overdue, boolean todayCheckedIn) {
        String key = normalizeMode(mode);
        if (total <= 0) {
            return switch (key) {
                case PersonaSettingsService.MODE_SCHOLAR -> "今天先制定 3 个高价值任务。";
                case PersonaSettingsService.MODE_STRICT -> "今日任务为空，先补齐计划再开始学习。";
                default -> "今天没有任务也没关系，先定一个小目标。";
            };
        }
        if (overdue > 0) {
            return switch (key) {
                case PersonaSettingsService.MODE_SCHOLAR -> "先清逾期项，再做高难度专项。";
                case PersonaSettingsService.MODE_STRICT -> "已有任务逾期，立即完成后再开新任务。";
                default -> "别急，我们先一起解决最紧迫的一项。";
            };
        }
        if (completed >= total) {
            return switch (key) {
                case PersonaSettingsService.MODE_SCHOLAR -> "今天完成了，建议再复盘 15 分钟。";
                case PersonaSettingsService.MODE_STRICT -> "任务已完成，提交复盘并确认明日安排。";
                default -> "今天已经做得很好，可以安心休息。";
            };
        }
        if (!todayCheckedIn) {
            return switch (key) {
                case PersonaSettingsService.MODE_SCHOLAR -> "先打卡，再进入高密度学习。";
                case PersonaSettingsService.MODE_STRICT -> "今日尚未打卡，请立即完成打卡。";
                default -> "先记录今天的状态，再决定学多少。";
            };
        }
        return switch (key) {
            case PersonaSettingsService.MODE_SCHOLAR -> "节奏还在，接着攻下一个专项。";
            case PersonaSettingsService.MODE_STRICT -> "打卡已完成，剩余任务按截止时间推进。";
            default -> "已经打卡了，按自己的节奏继续就好。";
        };
    }

    private String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return PersonaSettingsService.DEFAULT_MODE;
        }
        String normalized = mode.trim().toUpperCase(Locale.ROOT);
        return PersonaSettingsService.SUPPORTED_MODES.contains(normalized)
                ? normalized : PersonaSettingsService.DEFAULT_MODE;
    }
}