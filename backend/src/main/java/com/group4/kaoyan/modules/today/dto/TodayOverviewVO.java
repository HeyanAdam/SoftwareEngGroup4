package com.group4.kaoyan.modules.today.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.group4.kaoyan.modules.today.port.TodayNoticeItem;
import com.group4.kaoyan.modules.today.support.IsoOffsetDateTimeDeserializer;
import com.group4.kaoyan.modules.today.support.IsoOffsetDateTimeSerializer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 今日页聚合返回（{@code GET /api/v1/today/overview}）。
 *
 * <p>顶层字段按《契约_今日页DTO冻结与公共底座_V1.1》§3 冻结：
 * {@code serverTime / user / countdown / persona / todayPlan / weakKnowledgePoints
 * / reviewQuestions / recommendations / recentChat / notices / badges / degraded}。</p>
 *
 * <p>三条空值约定：列表空就是 {@code []}（构造时统一兜底），对象没数据才是 {@code null}，
 * 字符串没值就是 {@code null}（不返回字符串 "null"）。</p>
 */
public record TodayOverviewVO(
        @JsonSerialize(using = IsoOffsetDateTimeSerializer.class) @JsonDeserialize(using = IsoOffsetDateTimeDeserializer.class) OffsetDateTime serverTime,
        UserBrief user,
        Countdown countdown,
        PersonaBrief persona,
        TodayPlan todayPlan,
        List<WeakKnowledgePointVO> weakKnowledgePoints,
        List<ReviewQuestion> reviewQuestions,
        List<RecommendationBrief> recommendations,
        RecentChat recentChat,
        List<TodayNoticeItem> notices,
        Badges badges,
        List<String> degraded) {

    public TodayOverviewVO {
        weakKnowledgePoints = weakKnowledgePoints == null ? List.of() : List.copyOf(weakKnowledgePoints);
        reviewQuestions = reviewQuestions == null ? List.of() : List.copyOf(reviewQuestions);
        recommendations = recommendations == null ? List.of() : List.copyOf(recommendations);
        notices = notices == null ? List.of() : List.copyOf(notices);
        degraded = degraded == null ? List.of() : List.copyOf(degraded);
    }

    /** 用户基本信息；只有这块失败才允许 401/500，不参与降级。 */
    public record UserBrief(Long userId, String nickname, TargetSchool targetSchool) {
    }

    /** 目标院校；{@code schoolMajorId} 由院校表（V32）按院校 + 专业名称解析，查不到时为 null。 */
    public record TargetSchool(
            Long schoolMajorId,
            String schoolName,
            String majorName,
            String examSubjects) {
    }

    /** 考试倒计时；没有备考目标时整体为 null。 */
    public record Countdown(
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate examDate,
            Integer daysUntilExam,
            Milestone nearestMilestone) {
    }

    /** 最近的考研日历节点；日历由丁提供，未合并前为 null。 */
    public record Milestone(
            Long id,
            String stage,
            String title,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate date,
            Integer daysLeft) {
    }

    /** 数字人问候。{@code speak} 取数字人的自动朗读开关。 */
    public record PersonaBrief(String mode, String greeting, String mood, boolean speak) {
    }

    /** 今日计划；今天还没有计划时为 null。 */
    public record TodayPlan(
            Long planId,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate planDate,
            String title,
            Summary summary,
            List<Task> tasks) {

        public TodayPlan {
            tasks = tasks == null ? List.of() : List.copyOf(tasks);
        }
    }

    public record Summary(int completedTasks, int totalTasks, int studyMinutes, int streakDays) {
    }

    /**
     * 今日任务。{@code status} 原样沿用
     * {@code TODO / IN_PROGRESS / COMPLETED / CANCELLED}，不转成 DOING/DONE/SKIPPED。
     */
    public record Task(
            Long id,
            String title,
            String subject,
            Integer estimatedMinutes,
            String status,
            boolean overdue,
            Integer priority,
            Integer version,
            Long knowledgePointId,
            Long questionId,
            String sourceType,
            DeepLinkVO deepLink) {
    }

    /** 今日页待复习错题（与错题本同一聚合口径，只取前几条）。 */
    public record ReviewQuestion(
            Long questionId,
            String stemPreview,
            Long knowledgePointId,
            String difficulty,
            @JsonSerialize(using = IsoOffsetDateTimeSerializer.class) @JsonDeserialize(using = IsoOffsetDateTimeDeserializer.class) OffsetDateTime lastWrongAt,
            DeepLinkVO deepLink) {
    }

    /** 当前 ACTIVE 推荐。 */
    public record RecommendationBrief(
            Long id,
            String type,
            String title,
            String reason,
            List<String> reasonTags,
            BigDecimal score,
            Integer estimatedMinutes,
            Long knowledgePointId,
            Long questionId,
            DeepLinkVO deepLink) {

        public RecommendationBrief {
            reasonTags = reasonTags == null ? List.of() : List.copyOf(reasonTags);
        }
    }

    /** 最近一次答疑；没有会话时为 null。 */
    public record RecentChat(
            Long conversationId,
            String lastMessagePreview,
            @JsonSerialize(using = IsoOffsetDateTimeSerializer.class) @JsonDeserialize(using = IsoOffsetDateTimeDeserializer.class) OffsetDateTime updatedAt,
            DeepLinkVO deepLink) {
    }

    /** 角标；全 0 也返回。 */
    public record Badges(long unreadNotifications, int dueToday, int overdue) {
    }
}