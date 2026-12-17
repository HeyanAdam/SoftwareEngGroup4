package com.group4.kaoyan.modules.today.service;

import com.group4.kaoyan.modules.notification.service.NotificationService;
import com.group4.kaoyan.modules.persona.dto.PersonaOverviewVO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import com.group4.kaoyan.modules.persona.service.PersonaOverviewService;
import com.group4.kaoyan.modules.recommendation.dto.RecommendationListVO;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import com.group4.kaoyan.modules.studyplan.dto.StudyPlanVO;
import com.group4.kaoyan.modules.studyplan.dto.StudyTaskVO;
import com.group4.kaoyan.modules.studyplan.dto.TodayStudySummary;
import com.group4.kaoyan.modules.studyplan.service.StudyPlanService;
import com.group4.kaoyan.modules.school.service.SchoolMajorLookupService;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("今日页聚合")
class TodayOverviewServiceTest {

    private static final Long USER_ID = 10001L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
    private static final ZoneOffset OFFSET = ZoneOffset.ofHours(8);

    private StudyPlanService studyPlanService;
    private RecommendationService recommendationService;
    private PersonaOverviewService personaOverviewService;
    private NotificationService notificationService;
    private KnowledgeStateQueryService knowledgeStateQueryService;
    private WrongQuestionQueryService wrongQuestionQueryService;
    private TodayChatMapper todayChatMapper;
    private UserMapper userMapper;
    private UserStudyGoalMapper userStudyGoalMapper;
    private SchoolMajorLookupService schoolMajorLookupService;
    private TodayCacheService todayCacheService;

    @BeforeEach
    void setUp() {
        studyPlanService = mock(StudyPlanService.class);
        recommendationService = mock(RecommendationService.class);
        personaOverviewService = mock(PersonaOverviewService.class);
        notificationService = mock(NotificationService.class);
        knowledgeStateQueryService = mock(KnowledgeStateQueryService.class);
        wrongQuestionQueryService = mock(WrongQuestionQueryService.class);
        todayChatMapper = mock(TodayChatMapper.class);
        userMapper = mock(UserMapper.class);
        userStudyGoalMapper = mock(UserStudyGoalMapper.class);
        schoolMajorLookupService = mock(SchoolMajorLookupService.class);
        lenient().when(schoolMajorLookupService.findBySchoolIdAndName(any(), any()))
                .thenReturn(Optional.empty());
        todayCacheService = mock(TodayCacheService.class);
        when(todayCacheService.get(USER_ID)).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("正常聚合：11 个顶层字段齐全，任务状态保持 TODO/COMPLETED")
    void aggregatesAllSections() {
        stubHappyPath();
        TodayNoticeSource okSource = userId -> List.of(
                notice(1L, "2026-12-20"), notice(2L, "2026-12-18"),
                notice(3L, "2026-12-22"), notice(4L, "2026-12-19"),
                notice(5L, "2026-12-21"), notice(6L, "2026-12-25"));

        TodayOverviewService service = service(List.of(okSource));
        TodayOverviewVO vo = service.overview(USER_ID);

        assertEquals(USER_ID, vo.user().userId());
        assertEquals("演示学生", vo.user().nickname());
        assertEquals("电子科技大学", vo.user().targetSchool().schoolName());
        assertEquals(7L, vo.user().targetSchool().schoolMajorId());
        assertEquals("101|201|301|408", vo.user().targetSchool().examSubjects());
        assertEquals(LocalDate.of(2027, 12, 25), vo.countdown().examDate());
        assertEquals(374, vo.countdown().daysUntilExam());
        assertNull(vo.countdown().nearestMilestone());
        assertEquals("SCHOLAR", vo.persona().mode());
        assertTrue(vo.persona().speak());
        assertNull(vo.persona().mood());

        assertEquals(2, vo.todayPlan().tasks().size());
        assertEquals("COMPLETED", vo.todayPlan().tasks().get(0).status());
        assertEquals("TODO", vo.todayPlan().tasks().get(1).status());
        assertEquals("QUESTION", vo.todayPlan().tasks().get(1).deepLink().type());
        assertEquals("KNOWLEDGE_POINT", vo.todayPlan().tasks().get(0).deepLink().type());

        assertEquals(1, vo.weakKnowledgePoints().size());
        assertEquals(1, vo.reviewQuestions().size());
        assertTrue(vo.recommendations().isEmpty());
        assertEquals(50, vo.recentChat().lastMessagePreview().length());

        // 6 条来源合并后按日期升序，最多 5 条
        assertEquals(5, vo.notices().size());
        assertEquals(LocalDate.of(2026, 12, 18), vo.notices().get(0).date());
        assertEquals(2, vo.notices().get(0).daysLeft());

        assertEquals(1L, vo.badges().unreadNotifications());
        assertEquals(1, vo.badges().dueToday());
        assertEquals(1, vo.badges().overdue());
        assertTrue(vo.degraded().isEmpty());
        assertTrue(vo.serverTime().toString().endsWith("+08:00"));
        verify(todayCacheService).put(USER_ID, vo);
    }

    @Test
    @DisplayName("缓存命中时直接返回，不再查库")
    void returnsCachedOverview() {
        TodayOverviewVO cached = new TodayOverviewVO(
                OffsetDateTime.now(OFFSET), null, null, null, null,
                List.of(), List.of(), List.of(), null, List.of(),
                new TodayOverviewVO.Badges(0, 0, 0), List.of());
        when(todayCacheService.get(USER_ID)).thenReturn(Optional.of(cached));

        TodayOverviewVO vo = service(List.of()).overview(USER_ID);

        assertSame(cached, vo);
        verifyNoInteractions(userMapper, studyPlanService, personaOverviewService);
        verify(todayCacheService, never()).put(anyLong(), any());
    }

    @Test
    @DisplayName("单个通知来源异常：notices 降级，其余分区照常返回")
    void noticeSourceFailureDegradesOnlyNotices() {
        stubHappyPath();
        TodayNoticeSource broken = userId -> {
            throw new IllegalStateException("日历库连接失败");
        };
        TodayNoticeSource ok = userId -> List.of(notice(9L, "2026-12-17"));

        TodayOverviewVO vo = service(List.of(broken, ok)).overview(USER_ID);

        assertEquals(List.of("notices"), vo.degraded());
        assertEquals(1, vo.notices().size());
        assertEquals(9L, vo.notices().get(0).id());
        assertEquals(1L, vo.badges().unreadNotifications());
    }

    @Test
    @DisplayName("今日计划查询失败：todayPlan/badges 降级，其余分区不受影响")
    void planFailureDegradesPlanAndBadges() {
        stubUser();
        when(studyPlanService.today(USER_ID)).thenThrow(new IllegalStateException("db down"));
        when(personaOverviewService.overview(USER_ID)).thenReturn(persona());
        when(knowledgeStateQueryService.weakest(USER_ID, 3)).thenReturn(List.of(weak()));
        when(wrongQuestionQueryService.recent(USER_ID, 5)).thenReturn(List.of(review()));
        when(recommendationService.list(USER_ID, "TODAY", "NONE", null, 3))
                .thenReturn(new RecommendationListVO(List.of(), OffsetDateTime.now(OFFSET)));
        when(todayChatMapper.selectLatestConversation(USER_ID)).thenReturn(null);
        when(notificationService.unreadCount(USER_ID)).thenReturn(1L);

        TodayOverviewVO vo = service(List.of()).overview(USER_ID);

        assertNull(vo.todayPlan());
        assertNotNull(vo.persona());
        assertTrue(vo.degraded().contains("todayPlan"));
        assertTrue(vo.degraded().contains("badges"));
        assertEquals(1, vo.weakKnowledgePoints().size());
        assertEquals(1, vo.reviewQuestions().size());
        assertEquals(0, vo.badges().dueToday());
    }

    @Test
    @DisplayName("今天还没生成计划（planId=0）：todayPlan=null，属于正常空值，不进 degraded")
    void noPlanIsNormalNullWithoutDegradingBadges() {
        stubUser();
        when(studyPlanService.today(USER_ID)).thenReturn(new StudyPlanVO(
                0L, TODAY, "", LocalDate.of(2027, 12, 25), 374,
                TodayStudySummary.empty(), List.of()));
        when(personaOverviewService.overview(USER_ID)).thenReturn(persona());
        when(knowledgeStateQueryService.weakest(USER_ID, 3)).thenReturn(List.of());
        when(wrongQuestionQueryService.recent(USER_ID, 5)).thenReturn(List.of());
        when(recommendationService.list(USER_ID, "TODAY", "NONE", null, 3))
                .thenReturn(new RecommendationListVO(List.of(), OffsetDateTime.now(OFFSET)));
        when(todayChatMapper.selectLatestConversation(USER_ID)).thenReturn(null);
        when(notificationService.unreadCount(USER_ID)).thenReturn(2L);

        TodayOverviewVO vo = service(List.of()).overview(USER_ID);

        assertNull(vo.todayPlan());
        assertTrue(vo.degraded().isEmpty());
        assertEquals(2L, vo.badges().unreadNotifications());
        assertEquals(0, vo.badges().dueToday());
        assertEquals(0, vo.badges().overdue());
    }

    private TodayOverviewService service(List<TodayNoticeSource> sources) {
        Clock clock = Clock.fixed(
                LocalDateTime.of(2026, 12, 16, 9, 0).toInstant(OFFSET), OFFSET);
        return new TodayOverviewService(studyPlanService, recommendationService,
                personaOverviewService, notificationService, knowledgeStateQueryService,
                wrongQuestionQueryService, todayChatMapper, userMapper, userStudyGoalMapper,
                schoolMajorLookupService, todayCacheService, sources, clock);
    }

    private void stubHappyPath() {
        stubUser();
        when(studyPlanService.today(USER_ID)).thenReturn(plan());
        when(personaOverviewService.overview(USER_ID)).thenReturn(persona());
        when(knowledgeStateQueryService.weakest(USER_ID, 3)).thenReturn(List.of(weak()));
        when(wrongQuestionQueryService.recent(USER_ID, 5)).thenReturn(List.of(review()));
        when(recommendationService.list(USER_ID, "TODAY", "NONE", null, 3))
                .thenReturn(new RecommendationListVO(List.of(), OffsetDateTime.now(OFFSET)));
        when(todayChatMapper.selectLatestConversation(USER_ID)).thenReturn(chat());
        when(notificationService.unreadCount(USER_ID)).thenReturn(1L);
    }

    private void stubUser() {
        SysUser user = new SysUser();
        user.setId(USER_ID);
        user.setUsername("student_demo");
        user.setNickname("演示学生");
        when(userMapper.selectById(USER_ID)).thenReturn(user);

        UserStudyGoal goal = new UserStudyGoal();
        goal.setUserId(USER_ID);
        goal.setTargetSchoolId(1L);
        goal.setTargetSchoolName("电子科技大学");
        goal.setTargetMajor("计算机科学与技术");
        goal.setExamDate(LocalDate.of(2027, 12, 25));
        when(userStudyGoalMapper.selectByUserId(USER_ID, 1)).thenReturn(List.of(goal));
        // 院校表按「院校 id + 专业名称」解析出 school_major.id 与考试科目
        when(schoolMajorLookupService.findBySchoolIdAndName(1L, "计算机科学与技术"))
                .thenReturn(Optional.of(new SchoolMajorLookupService.SchoolMajorBrief(
                        7L, "081200", "计算机科学与技术", "101|201|301|408")));
    }

    private StudyPlanVO plan() {
        StudyTaskVO completed = new StudyTaskVO(11L, "数据结构基础复盘", "专业课", "数据结构基础",
                25, null, "COMPLETED", false, 60, 0, null, 5L, "PLAN", null);
        StudyTaskVO todo = new StudyTaskVO(12L, "错题重做：栈和队列", "专业课", "栈与队列",
                10, OffsetDateTime.of(2026, 12, 16, 21, 0, 0, 0, OFFSET), "TODO", true, 55, 0,
                3001L, 8L, "WRONG_BOOK", null);
        return new StudyPlanVO(1L, TODAY, "今日学习", LocalDate.of(2027, 12, 25), 374,
                new TodayStudySummary(1, 4, 25, 0), List.of(completed, todo));
    }

    private PersonaOverviewVO persona() {
        PersonaSettingsVO settings = new PersonaSettingsVO(
                "SCHOLAR", true, true, false, new BigDecimal("1.00"), "DEFAULT");
        return new PersonaOverviewVO(settings, "早上好，先完成一项最小任务。", false, 0, 0, 4, 1, 1, 60);
    }

    private WeakKnowledgePointVO weak() {
        return new WeakKnowledgePointVO(5L, "级数的敛散性", "数学一", new BigDecimal("0.32"),
                "针对练习", 5, 7, OffsetDateTime.now(OFFSET),
                com.group4.kaoyan.modules.today.dto.DeepLinkVO.knowledgePoint(5L));
    }

    private WrongQuestionVO review() {
        return new WrongQuestionVO(3001L, "栈与队列的特点是（ ）", "MEDIUM", 8L,
                3, OffsetDateTime.now(OFFSET),
                com.group4.kaoyan.modules.today.dto.DeepLinkVO.question(3001L));
    }

    private RecentChatRow chat() {
        RecentChatRow row = new RecentChatRow();
        row.setConversationId(9L);
        row.setLastMessagePreview("那这个级数为什么是条件收敛：".repeat(5));
        row.setUpdatedAt(LocalDateTime.of(2026, 12, 15, 13, 0));
        return row;
    }

    private TodayNoticeItem notice(Long id, String date) {
        return new TodayNoticeItem(id, "CALENDAR", "节点" + id, LocalDate.parse(date), null);
    }
}