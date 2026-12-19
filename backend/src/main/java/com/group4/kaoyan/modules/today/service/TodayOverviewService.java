package com.group4.kaoyan.modules.today.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.StudyTimeUtils;
import com.group4.kaoyan.modules.notification.service.NotificationService;
import com.group4.kaoyan.modules.persona.dto.PersonaOverviewVO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import com.group4.kaoyan.modules.persona.service.PersonaOverviewService;
import com.group4.kaoyan.modules.recommendation.dto.RecommendationVO;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import com.group4.kaoyan.modules.school.service.SchoolMajorLookupService;
import com.group4.kaoyan.modules.studyplan.dto.StudyPlanVO;
import com.group4.kaoyan.modules.studyplan.dto.StudyTaskVO;
import com.group4.kaoyan.modules.studyplan.dto.TodayStudySummary;
import com.group4.kaoyan.modules.studyplan.service.StudyPlanService;
import com.group4.kaoyan.modules.today.dto.DeepLinkVO;
import com.group4.kaoyan.modules.today.dto.TodayOverviewVO;
import com.group4.kaoyan.modules.today.dto.WeakKnowledgePointVO;
import com.group4.kaoyan.modules.today.dto.WrongQuestionVO;
import com.group4.kaoyan.modules.today.entity.RecentChatRow;
import com.group4.kaoyan.modules.today.mapper.TodayChatMapper;
import com.group4.kaoyan.modules.today.port.TodayNoticeItem;
import com.group4.kaoyan.modules.today.port.TodayNoticeSource;
import com.group4.kaoyan.modules.user.entity.SysUser;
import com.group4.kaoyan.modules.user.entity.UserStudyGoal;
import com.group4.kaoyan.modules.user.mapper.UserMapper;
import com.group4.kaoyan.modules.user.mapper.UserStudyGoalMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 今日页聚合（手册 §8）。只做组合，不写新业务逻辑。
 *
 * <p>分区隔离：每个子分区单独 try/catch，子模块失败只把顶层字段名写进
 * {@code degraded} 并返回空值，绝不让整个接口 500；{@code user} 是唯一不降级的分区。</p>
 *
 * <p>缓存：先查 {@code today:overview:{userId}}，未命中再聚合，成功后写回 60 秒。
 * Redis 异常由 {@link TodayCacheService} 内部兜住，等价于未命中。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TodayOverviewService {

    /** 今日页薄弱知识点条数（契约 §5.2 要求至少 3 条可得）。 */
    private static final int WEAK_LIMIT = 3;
    /** 今日页待复习错题条数上限。 */
    private static final int REVIEW_LIMIT = 5;
    /** 今日页推荐条数上限。 */
    private static final int RECOMMENDATION_LIMIT = 3;
    /** 通知 / 日历最多 5 条（Port 契约）。 */
    private static final int NOTICE_LIMIT = 5;
    /** 最近答疑预览长度（契约 §3.2 ≤ 50 字）。 */
    private static final int CHAT_PREVIEW_LENGTH = 50;

    private final StudyPlanService studyPlanService;
    private final RecommendationService recommendationService;
    private final PersonaOverviewService personaOverviewService;
    private final NotificationService notificationService;
    private final KnowledgeStateQueryService knowledgeStateQueryService;
    private final WrongQuestionQueryService wrongQuestionQueryService;
    private final TodayChatMapper todayChatMapper;
    private final UserMapper userMapper;
    private final UserStudyGoalMapper userStudyGoalMapper;
    private final SchoolMajorLookupService schoolMajorLookupService;
    private final TodayCacheService todayCacheService;
    private final List<TodayNoticeSource> noticeSources;
    private final Clock studyClock;

    public TodayOverviewVO overview(Long userId) {
        return todayCacheService.get(userId).orElseGet(() -> {
            TodayOverviewVO fresh = aggregate(userId);
            todayCacheService.put(userId, fresh);
            return fresh;
        });
    }

    private TodayOverviewVO aggregate(Long userId) {
        List<String> degraded = new ArrayList<>();
        LocalDate today = LocalDate.now(studyClock);
        OffsetDateTime serverTime = StudyTimeUtils.nowOffset();

        // 1) user：唯一不降级的分区。用户不存在属于数据缺陷，直接 404。
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(404, "用户不存在");
        }
        UserStudyGoal goal = findActiveGoal(userId);

        // 2) todayPlan：查询失败 → null + degraded；「今天还没生成计划」（planId=0）是正常状态
        StudyPlanVO plan = null;
        boolean planFailed = false;
        try {
            plan = studyPlanService.today(userId);
        } catch (Exception e) {
            planFailed = true;
            degraded.add("todayPlan");
            log.warn("今日页读取今日计划失败 field=todayPlan userId={} err={}", userId, e.getMessage());
        }
        boolean hasPlan = hasPlan(plan);
        TodayStudySummary summary = !hasPlan || plan.summary() == null
                ? TodayStudySummary.empty() : plan.summary();

        // 3) countdown：优先复用 StudyPlanService 的口径；计划不可用时按备考目标兜底。
        TodayOverviewVO.Countdown countdown = buildCountdown(hasPlan ? plan : null, goal);

        // 4) persona：失败 → null + degraded
        TodayOverviewVO.PersonaBrief persona = safePersona(userId, degraded);

        // 5) 薄弱知识点
        List<WeakKnowledgePointVO> weak = safeList(
                () -> knowledgeStateQueryService.weakest(userId, WEAK_LIMIT),
                "weakKnowledgePoints", degraded);

        // 6) 待复习错题
        List<TodayOverviewVO.ReviewQuestion> reviewQuestions = safeList(
                () -> wrongQuestionQueryService.recent(userId, REVIEW_LIMIT).stream()
                        .map(this::toReviewQuestion)
                        .toList(),
                "reviewQuestions", degraded);

        // 7) 推荐
        List<TodayOverviewVO.RecommendationBrief> recommendations = safeList(
                () -> recommendationService.list(userId, "TODAY", "NONE", null,
                                RECOMMENDATION_LIMIT)
                        .items().stream()
                        .map(this::toRecommendation)
                        .toList(),
                "recommendations", degraded);

        // 8) 最近答疑
        TodayOverviewVO.RecentChat recentChat = safe(
                () -> toRecentChat(todayChatMapper.selectLatestConversation(userId)),
                "recentChat", degraded);

        // 9) 通知 / 日历：逐个来源合并，单个来源失败只降级 notices
        List<TodayNoticeItem> notices = loadNotices(userId, today, degraded);

        // 10) badges
        TodayOverviewVO.Badges badges = buildBadges(userId, plan, hasPlan, planFailed, today, degraded);

        TodayOverviewVO.TodayPlan todayPlan = toTodayPlan(plan, hasPlan);

        return new TodayOverviewVO(
                serverTime,
                new TodayOverviewVO.UserBrief(userId, nicknameOf(user), targetSchoolOf(goal)),
                countdown,
                persona,
                todayPlan,
                weak,
                reviewQuestions,
                recommendations,
                recentChat,
                notices,
                badges,
                degraded);
    }

    private UserStudyGoal findActiveGoal(Long userId) {
        try {
            List<UserStudyGoal> goals = userStudyGoalMapper.selectByUserId(userId, 1);
            return goals == null || goals.isEmpty() ? null : goals.get(0);
        } catch (Exception e) {
            log.warn("今日页读取备考目标失败，倒计时与目标院校按空处理 userId={} err={}",
                    userId, e.getMessage());
            return null;
        }
    }

    private TodayOverviewVO.Countdown buildCountdown(StudyPlanVO plan, UserStudyGoal goal) {
        LocalDate examDate = null;
        Integer daysUntil = null;
        if (plan != null && plan.examDate() != null) {
            examDate = plan.examDate();
            daysUntil = plan.daysUntilExam();
        } else if (goal != null && goal.getExamDate() != null) {
            examDate = goal.getExamDate();
            daysUntil = (int) ChronoUnit.DAYS.between(LocalDate.now(studyClock), examDate);
            if (daysUntil < 0) {
                daysUntil = 0;
            }
        }
        if (examDate == null) {
            return null;
        }
        return new TodayOverviewVO.Countdown(examDate, daysUntil, null);
    }

    // [精读] 所属任务：AI 数字人（外部接入点：今日页“寄语”卡片）。直接复用 personaOverviewService.overview，失败由 safe(...) 捕获 → degraded 记 "persona"，今日页其余模块不受影响。
    // [精读] 易混：speak 取自 settings.autoRead（不是 voiceEnabled）；mood 现在没有数据来源恒为 null；mode 兜底写的 SCHOLAR 是今日页自己的兜底，与 Persona 模块默认 GENTLE 不同，前端只把 mode 当文本标签展示。
    private TodayOverviewVO.PersonaBrief safePersona(Long userId,
                                                     List<String> degraded) {
        PersonaOverviewVO overview = safe(() -> personaOverviewService.overview(userId),
                "persona", degraded);
        if (overview == null) {
            return null;
        }
        PersonaSettingsVO settings = overview.settings();
        String mode = settings == null || settings.mode() == null ? "SCHOLAR" : settings.mode();
        boolean speak = settings != null && Boolean.TRUE.equals(settings.autoRead());
        // mood 目前没有现成来源（PersonaOverviewVO 无该字段），本期统一返回 null，由 Persona 模块后续提供。
        return new TodayOverviewVO.PersonaBrief(mode, overview.greeting(), null, speak);
    }

    private TodayOverviewVO.TodayPlan toTodayPlan(StudyPlanVO plan, boolean hasPlan) {
        if (!hasPlan) {
            return null;
        }
        List<TodayOverviewVO.Task> tasks = plan.tasks() == null ? List.of()
                : plan.tasks().stream().map(this::toTask).toList();
        TodayStudySummary summary = plan.summary() == null ? TodayStudySummary.empty() : plan.summary();
        return new TodayOverviewVO.TodayPlan(
                plan.planId(),
                plan.planDate(),
                plan.title(),
                new TodayOverviewVO.Summary(summary.completedTasks(), summary.totalTasks(),
                        summary.studyMinutes(), summary.streakDays()),
                tasks);
    }

    /** 今天还没生成计划时，{@code StudyPlanService.today()} 返回 planId=0 的空壳，这里统一映射成 null。 */
    static boolean hasPlan(StudyPlanVO plan) {
        return plan != null && plan.planId() != null && plan.planId() != 0L;
    }

    private TodayOverviewVO.Task toTask(StudyTaskVO task) {
        return new TodayOverviewVO.Task(
                task.id(),
                task.title(),
                task.subject(),
                task.estimatedMinutes(),
                task.status(),
                task.overdue(),
                task.priority(),
                task.version(),
                task.knowledgePointId(),
                task.questionId(),
                task.sourceType(),
                DeepLinkVO.forTask(task.id(), task.questionId(), task.knowledgePointId()));
    }

    private TodayOverviewVO.ReviewQuestion toReviewQuestion(WrongQuestionVO item) {
        return new TodayOverviewVO.ReviewQuestion(
                item.questionId(),
                item.stemPreview(),
                item.knowledgePointId(),
                item.difficulty(),
                item.lastWrongAt(),
                DeepLinkVO.question(item.questionId()));
    }

    private TodayOverviewVO.RecommendationBrief toRecommendation(RecommendationVO item) {
        Long knowledgePointId = item.knowledgePoint() == null ? null : item.knowledgePoint().id();
        Long questionId = item.question() == null ? null : item.question().id();
        DeepLinkVO deepLink = DeepLinkVO.question(questionId);
        if (deepLink == null) {
            deepLink = DeepLinkVO.knowledgePoint(knowledgePointId);
        }
        return new TodayOverviewVO.RecommendationBrief(
                item.id(), item.type(), item.title(), item.reason(), item.reasonTags(),
                scaleScore(item.score()), item.estimatedMinutes(),
                knowledgePointId, questionId, deepLink);
    }

    private TodayOverviewVO.RecentChat toRecentChat(RecentChatRow row) {
        if (row == null) {
            return null;
        }
        return new TodayOverviewVO.RecentChat(
                row.getConversationId(),
                preview(row.getLastMessagePreview(), CHAT_PREVIEW_LENGTH),
                StudyTimeUtils.toOffset(row.getUpdatedAt()),
                null);
    }

    /**
     * 注入 {@code List<TodayNoticeSource>}：默认实现 + 丁的实现同时存在时逐个调用。
     * 单个来源抛异常 → {@code notices} 进 degraded，其余来源结果照常返回。
     */
    private List<TodayNoticeItem> loadNotices(Long userId, LocalDate today, List<String> degraded) {
        Map<String, TodayNoticeItem> merged = new LinkedHashMap<>();
        boolean failed = false;
        for (TodayNoticeSource source : noticeSources) {
            try {
                List<TodayNoticeItem> items = source.loadForToday(userId);
                if (items == null) {
                    continue;
                }
                for (TodayNoticeItem item : items) {
                    if (item == null) {
                        continue;
                    }
                    merged.putIfAbsent(item.category() + ":" + item.id(), item);
                }
            } catch (Exception e) {
                failed = true;
                log.warn("今日页通知来源异常，已降级分区 userId={} source={} err={}",
                        userId, source.getClass().getSimpleName(), e.getMessage());
            }
        }
        if (failed) {
            degraded.add("notices");
        }
        return merged.values().stream()
                .map(item -> withDaysLeft(item, today))
                .sorted(Comparator.comparing(TodayNoticeItem::date,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(NOTICE_LIMIT)
                .toList();
    }

    private TodayNoticeItem withDaysLeft(TodayNoticeItem item, LocalDate today) {
        if (item.daysLeft() != null || item.date() == null) {
            return item;
        }
        int daysLeft = (int) ChronoUnit.DAYS.between(today, item.date());
        return new TodayNoticeItem(item.id(), item.category(), item.title(), item.date(), daysLeft);
    }

    private TodayOverviewVO.Badges buildBadges(Long userId, StudyPlanVO plan, boolean hasPlan,
                                               boolean planFailed, LocalDate today,
                                               List<String> degraded) {
        long unread = 0;
        boolean failed = false;
        try {
            unread = notificationService.unreadCount(userId);
        } catch (Exception e) {
            failed = true;
            log.warn("今日页未读通知数失败，角标按 0 处理 userId={} err={}", userId, e.getMessage());
        }
        int dueToday = 0;
        int overdue = 0;
        // 「今天还没生成计划」是正常状态：角标为 0，不降级；只有查询抛异常才算降级。
        if (planFailed) {
            failed = true;
        } else if (hasPlan && plan.tasks() != null) {
            for (StudyTaskVO task : plan.tasks()) {
                if (task.overdue()) {
                    overdue++;
                }
                if (isDueToday(task, today)) {
                    dueToday++;
                }
            }
        }
        if (failed) {
            degraded.add("badges");
        }
        return new TodayOverviewVO.Badges(unread, dueToday, overdue);
    }

    private static boolean isDueToday(StudyTaskVO task, LocalDate today) {
        if (task.dueAt() == null) {
            return false;
        }
        if ("COMPLETED".equals(task.status()) || "CANCELLED".equals(task.status())) {
            return false;
        }
        return task.dueAt().atZoneSameInstant(StudyTimeUtils.SERVER_OFFSET).toLocalDate().equals(today);
    }

    private TodayOverviewVO.TargetSchool targetSchoolOf(UserStudyGoal goal) {
        if (goal == null) {
            return null;
        }
        // 目标记录只存了院校 id + 专业名称，deepLink 要的 school_major.id 在这里解析；
        // 院校表异常时降级为 null，不影响今日页其它区块。
        Long schoolMajorId = null;
        String examSubjects = null;
        try {
            var major = schoolMajorLookupService
                    .findBySchoolIdAndName(goal.getTargetSchoolId(), goal.getTargetMajor());
            if (major.isPresent()) {
                schoolMajorId = major.get().id();
                examSubjects = major.get().examSubjects();
            }
        } catch (RuntimeException e) {
            log.debug("目标专业解析失败，schoolMajorId 留空：{}", e.getMessage());
        }
        return new TodayOverviewVO.TargetSchool(
                schoolMajorId, goal.getTargetSchoolName(), goal.getTargetMajor(), examSubjects);
    }

    private static String nicknameOf(SysUser user) {
        return user.getNickname() == null || user.getNickname().isBlank()
                ? user.getUsername() : user.getNickname();
    }

    private static BigDecimal scaleScore(BigDecimal score) {
        return score == null ? null : score.setScale(2, RoundingMode.HALF_UP);
    }

    private static String preview(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength);
    }

    /** 通用分区隔离：异常 → 记 WARN + 顶层字段名进 degraded + 返回 null。 */
    private <T> T safe(Supplier<T> supplier, String field, List<String> degraded) {
        try {
            return supplier.get();
        } catch (Exception e) {
            degraded.add(field);
            log.warn("今日页分区失败 field={} err={}", field, e.getMessage());
            return null;
        }
    }

    /** 列表分区：异常或 null → 空列表 + degraded。 */
    private <T> List<T> safeList(Supplier<List<T>> supplier, String field, List<String> degraded) {
        List<T> value = safe(supplier, field, degraded);
        return value == null ? List.of() : value;
    }
}