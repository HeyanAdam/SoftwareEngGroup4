package com.group4.kaoyan.modules.studyplan.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.StudyTimeUtils;
import com.group4.kaoyan.modules.studyplan.dto.StudyPlanVO;
import com.group4.kaoyan.modules.studyplan.dto.StudyTaskVO;
import com.group4.kaoyan.modules.studyplan.dto.TodayStudySummary;
import com.group4.kaoyan.modules.studyplan.entity.StudyPlan;
import com.group4.kaoyan.modules.studyplan.entity.StudyTask;
import com.group4.kaoyan.modules.studyplan.mapper.StudyPlanMapper;
import com.group4.kaoyan.modules.studyplan.mapper.StudyTaskMapper;
import com.group4.kaoyan.modules.user.entity.UserProfile;
import com.group4.kaoyan.modules.user.entity.UserStudyGoal;
import com.group4.kaoyan.modules.user.mapper.UserProfileMapper;
import com.group4.kaoyan.modules.user.mapper.UserStudyGoalMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 学习计划 Service。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StudyPlanService {

    private final StudyPlanMapper studyPlanMapper;
    private final StudyTaskMapper studyTaskMapper;
    private final UserStudyGoalMapper userStudyGoalMapper;
    private final UserProfileMapper userProfileMapper;
    private final com.group4.kaoyan.modules.today.service.TodayCacheEvictor todayCacheEvictor;
    private final Clock studyClock;

    /**
     * 获取今日学习计划。没有计划时返回空结构,不返回 404。
     */
    @Transactional(readOnly = true)
    public StudyPlanVO today(Long userId) {
        LocalDate today = LocalDate.now(studyClock);

        // 1. 有效备考目标
        UserStudyGoal goal = findActiveGoal(userId);
        LocalDate examDate = goal != null ? goal.getExamDate() : null;
        Integer daysUntilExam = null;
        if (examDate != null) {
            daysUntilExam = (int) ChronoUnit.DAYS.between(LocalDate.now(studyClock), examDate);
            if (daysUntilExam < 0) daysUntilExam = 0;
        }

        // 2. 今日计划。手工任务和推荐接受任务都按 user_id + plan_date 归属今日，
        //    不再只依赖 plan_id，避免“任务存在但计划容器为空”时整页显示空白。
        StudyPlan plan = studyPlanMapper.selectByUserAndDate(userId, today);
        List<StudyTask> tasks = studyTaskMapper.selectByUserAndDate(userId, today);
        if (plan == null && tasks.isEmpty()) {
            return new StudyPlanVO(0L, today, "", examDate, daysUntilExam,
                    TodayStudySummary.empty(), Collections.emptyList());
        }

        // 3. 任务
        List<StudyTaskVO> taskVOs = tasks.stream()
                .map(t -> toTaskVO(t, LocalDateTime.now(studyClock)))
                .toList();

        // 4. Summary
        TodayStudySummary summary = computeSummary(tasks);

        return new StudyPlanVO(plan == null ? 0L : plan.getId(), today,
                plan == null ? "" : plan.getTitle(),
                examDate, daysUntilExam, summary, taskVOs);
    }

    /**
     * 生成今日学习计划。已有则直接返回,无备考目标则抛 400。
     */
    @Transactional(rollbackFor = Exception.class)
    public StudyPlanVO generate(Long userId) {
        LocalDate today = LocalDate.now(studyClock);

        // 已有非空计划 → 直接返回
        StudyPlan existing = studyPlanMapper.selectByUserAndDate(userId, today);
        List<StudyTask> existingTasks = studyTaskMapper.selectByUserAndDate(userId, today);
        if (existing != null && !existingTasks.isEmpty()) {
            return today(userId);
        }

        // 必须有有效备考目标
        UserStudyGoal goal = findActiveGoal(userId);
        if (goal == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请先填写备考目标");
        }

        StudyPlan plan = existing != null ? existing : createPlan(userId, today, buildTitle(goal));

        // 生成 1~3 个任务
        generateTasks(userId, plan, goal);

        // 计划生成/重新生成会改变今日页，事务提交后失效缓存
        todayCacheEvictor.evictAfterCommit(userId);
        return today(userId);
    }

    /**
     * 获取或创建今日计划容器。手工添加任务时调用，不自动生成任务。
     */
    @Transactional(rollbackFor = Exception.class)
    public StudyPlan ensureTodayPlan(Long userId) {
        return ensurePlan(userId, LocalDate.now(studyClock));
    }

    /**
     * 获取或创建指定日期的计划容器。接受推荐时可指定未来日期。
     */
    @Transactional(rollbackFor = Exception.class)
    public StudyPlan ensurePlan(Long userId, LocalDate date) {
        StudyPlan existing = studyPlanMapper.selectByUserAndDate(userId, date);
        if (existing != null) {
            return existing;
        }
        UserStudyGoal goal = findActiveGoal(userId);
        StudyPlan created = createPlan(userId, date,
                goal == null ? "考研学习计划" : buildTitle(goal));
        // 新建计划容器同样会让今日页 todayPlan 从 null 变为对象
        todayCacheEvictor.evictAfterCommit(userId);
        return created;
    }

    // ===== 内部方法 =====

    private StudyPlan createPlan(Long userId, LocalDate date, String title) {
        StudyPlan plan = new StudyPlan();
        LocalDateTime now = LocalDateTime.now(studyClock);
        plan.setUserId(userId);
        plan.setPlanDate(date);
        plan.setTitle(title);
        plan.setStatus("ACTIVE");
        plan.setVersion(0);
        plan.setCreateTime(now);
        plan.setUpdateTime(now);
        try {
            studyPlanMapper.insert(plan);
            return plan;
        } catch (DataIntegrityViolationException e) {
            StudyPlan concurrent = studyPlanMapper.selectByUserAndDate(userId, date);
            if (concurrent == null) {
                throw e;
            }
            log.info("并发创建今日计划，复用已有记录 userId={}", userId);
            return concurrent;
        }
    }

    private UserStudyGoal findActiveGoal(Long userId) {
        List<UserStudyGoal> goals = userStudyGoalMapper.selectByUserId(userId, 1);
        return goals.isEmpty() ? null : goals.get(0);
    }

    private String buildTitle(UserStudyGoal goal) {
        if (goal.getTargetSchoolName() != null && !goal.getTargetSchoolName().isBlank()) {
            return goal.getTargetSchoolName() + (goal.getTargetMajor() != null
                    ? " " + goal.getTargetMajor() : "") + " 备考计划";
        }
        return "考研学习计划";
    }

    private void generateTasks(Long userId, StudyPlan plan, UserStudyGoal goal) {
        LocalDate today = plan.getPlanDate();
        LocalDateTime now = LocalDateTime.now(studyClock);
        LocalDateTime dayEnd = today.atTime(23, 59, 59);

        // 从目标单科分构造任务:有单科分 → 每个科目一个任务,无则 1 个通用任务
        List<String> subjects = extractSubjects(goal);
        int taskCount = Math.max(1, Math.min(3, subjects.size()));
        if (subjects.isEmpty()) {
            subjects = List.of("综合");
        }
        int dailyMinutes = dailyTargetMinutes(userId, taskCount);
        int taskMinutes = Math.max(10, dailyMinutes / taskCount);
        // 画像薄弱点优先作为知识点与任务标题,没有则退回「基础知识点复习」
        List<String> weakPoints = extractWeakPoints(userId);

        for (int i = 0; i < taskCount; i++) {
            String subject = subjects.get(i);
            String weak = weakPoints.isEmpty() ? null : weakPoints.get(i % weakPoints.size());
            StudyTask task = new StudyTask();
            task.setPlanId(plan.getId());
            task.setUserId(userId);
            task.setPlanDate(today);
            task.setTitle(weak == null ? subject + "：基础知识点复习" : subject + "：" + weak + " 巩固");
            task.setSubject(subject);
            task.setKnowledgePoint(weak);
            task.setEstimatedMinutes(taskMinutes);
            task.setDueAt(dayEnd);
            task.setStatus("TODO");
            task.setPriority(50 + i * 10); // 50, 60, 70
            task.setVersion(0);
            task.setCreateTime(now);
            task.setUpdateTime(now);
            studyTaskMapper.insert(task);
        }
    }

    private List<String> extractSubjects(UserStudyGoal goal) {
        Set<String> subjects = new LinkedHashSet<>();
        if (goal.getTargetSubjectScores() != null) {
            String json = goal.getTargetSubjectScores().toString().toLowerCase();
            if (json.contains("english") || json.contains("英语")) subjects.add("英语");
            if (json.contains("math") || json.contains("数学")) subjects.add("数学");
            if (json.contains("politics") || json.contains("政治")) subjects.add("政治");
            if (json.contains("professional") || json.contains("major")
                    || json.contains("专业课") || json.contains("408")) {
                subjects.add("专业课");
            }
        }
        return new ArrayList<>(subjects);
    }

    private int dailyTargetMinutes(Long userId, int taskCount) {
        UserProfile profile = userProfileMapper.selectByUserId(userId);
        int weekly = profile == null || profile.getWeeklyStudyMinutes() == null
                ? 0 : profile.getWeeklyStudyMinutes();
        if (weekly <= 0) {
            return taskCount * 30;
        }
        return Math.max(30, Math.min(240, weekly / 7));
    }

    /** 读取画像薄弱点，作为任务知识点/标题的首选；无画像或无薄弱点时返回空列表。 */
    private List<String> extractWeakPoints(Long userId) {
        UserProfile profile = userProfileMapper.selectByUserId(userId);
        if (profile == null || profile.getWeakPointsJson() == null) {
            return List.of();
        }
        Object raw = profile.getWeakPointsJson();
        List<String> points = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                String v = weakPointText(item);
                if (v != null) points.add(v);
            }
        } else if (raw instanceof Map<?, ?> map && map.get("points") instanceof List<?> list) {
            for (Object item : list) {
                String v = weakPointText(item);
                if (v != null) points.add(v);
            }
        } else {
            // JSON 字符串兜底：去掉括号与引号后按逗号切分
            String text = String.valueOf(raw).replace("[", "").replace("]", "")
                    .replace("\"", "").trim();
            for (String part : text.split(",")) {
                String v = part.trim();
                if (!v.isEmpty() && !v.contains(":")) points.add(v);
            }
        }
        return points.stream().distinct().limit(3).toList();
    }

    private String weakPointText(Object item) {
        if (item == null) return null;
        if (item instanceof Map<?, ?> m) {
            for (String key : List.of("knowledgePoint", "name", "point")) {
                Object v = m.get(key);
                if (v != null && !String.valueOf(v).isBlank()) return String.valueOf(v);
            }
            return null;
        }
        String s = String.valueOf(item);
        return s.isBlank() ? null : s;
    }

    public static TodayStudySummary computeSummary(List<StudyTask> tasks) {
        int completed = 0;
        int total = 0;
        int studyMinutes = 0;
        for (StudyTask t : tasks) {
            if ("CANCELLED".equals(t.getStatus())) continue;
            total++;
            if ("COMPLETED".equals(t.getStatus())) {
                completed++;
                studyMinutes += t.getEstimatedMinutes() != null ? t.getEstimatedMinutes() : 0;
            }
        }
        return new TodayStudySummary(completed, total, studyMinutes, 0);
    }

    public static StudyTaskVO toTaskVO(StudyTask t, LocalDateTime now) {
        boolean overdue = !"COMPLETED".equals(t.getStatus())
                && !"CANCELLED".equals(t.getStatus())
                && t.getDueAt() != null
                && t.getDueAt().isBefore(now);
        return new StudyTaskVO(t.getId(), t.getTitle(), t.getSubject(),
                t.getKnowledgePoint(), t.getEstimatedMinutes(),
                StudyTimeUtils.toOffset(t.getDueAt()),
                t.getStatus(), overdue, t.getPriority(), t.getVersion(),
                t.getQuestionId(), t.getKnowledgePointId(), t.getSourceType(), t.getSourceId());
    }
}
