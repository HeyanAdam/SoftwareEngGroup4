import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { UNAUTHORIZED_EVENT, type UnauthorizedDetail } from '../../shared/api/request'
import { PERMISSIONS } from '../../shared/constants/permissions'
import { useAuthStore } from '../stores/auth'
import { useAdminAuthStore } from '../stores/adminAuth'
import {
  decideAccess,
  hasAdminScope,
  INTERVIEW_PERMISSION,
  MOCK_PERMISSION,
  resolveLandingPath,
  SCHOOL_PERMISSION,
  STUDY_PLAN_PERMISSIONS,
  TODAY_PERMISSION,
} from './access'

declare module 'vue-router' {
  interface RouteMeta {
    /** 是否需要登录，缺省为 true（公开页面显式写 false） */
    requiresAuth?: boolean
    /** 进入该路由所需权限码（数组为「或」逻辑：命中任意一个即放行） */
    permission?: string | string[]
    /** 进入该路由所需角色（任一命中即可） */
    roles?: string[]
    /** 是否为后台路由域：true 时使用后台 Store / 令牌 / 登录页 */
    adminScope?: boolean
    /** 页面标题：占位组件据此显示所属页面名 */
    title?: string
  }
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('../../features/auth/LoginPage.vue'),
    meta: { requiresAuth: false },
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('../../features/auth/RegisterPage.vue'),
    meta: { requiresAuth: false },
  },
  {
    path: '/forgot-password',
    name: 'ForgotPassword',
    component: () => import('../../features/auth/ForgotPasswordPage.vue'),
    meta: { requiresAuth: false },
  },
  {
    path: '/401',
    name: 'Unauthorized',
    component: () => import('../../features/auth/error/UnauthorizedPage.vue'),
    meta: { requiresAuth: false },
  },
  {
    path: '/403',
    name: 'Forbidden',
    component: () => import('../../features/auth/error/ForbiddenPage.vue'),
    meta: { requiresAuth: false },
  },
  {
    path: '/429',
    name: 'TooManyRequests',
    component: () => import('../../features/auth/error/TooManyRequestsPage.vue'),
    meta: { requiresAuth: false },
  },
  // ---- 后台登录页：独立于学生端壳层，不显示学生侧栏 ----
  {
    path: '/admin/login',
    name: 'AdminLogin',
    component: () => import('../../features/admin/login/AdminLoginPage.vue'),
    meta: { requiresAuth: false, adminScope: true },
  },
  // ---- 后台壳层：/admin 及其子路由 ----
  {
    path: '/admin',
    component: () => import('../../features/admin/layout/AdminLayout.vue'),
    meta: { requiresAuth: true, adminScope: true },
    children: [
      {
        path: '',
        redirect: '/admin/dashboard',
      },
      {
        path: 'dashboard',
        name: 'AdminDashboard',
        component: () => import('../../features/admin/dashboard/AdminDashboardPage.vue'),
        meta: { permission: 'admin:user:list' },
      },
      {
        path: 'users',
        name: 'AdminUsers',
        component: () => import('../../features/admin/users/AdminUsersPage.vue'),
        meta: { permission: 'admin:user:list' },
      },
      {
        path: 'roles',
        name: 'AdminRoles',
        component: () => import('../../features/admin/roles/AdminRolesPage.vue'),
        meta: { permission: 'admin:role:list' },
      },
      {
        path: 'permissions',
        name: 'AdminPermissions',
        component: () => import('../../features/admin/permissions/AdminPermissionsPage.vue'),
        meta: { permission: 'admin:role:list' },
      },
      {
        path: 'logs',
        name: 'AdminLogs',
        component: () => import('../../features/admin/login-logs/AdminLogsPage.vue'),
        meta: { permission: 'admin:user:list' },
      },
      {
        // 知识库管理：按契约 §10，进入页面只需 kb:view
        path: 'knowledge',
        name: 'AdminKnowledge',
        component: () => import('../../features/admin/knowledge/AdminKnowledgePage.vue'),
        meta: { permission: 'kb:view' },
      },
      {
        // 资讯提醒（成员丁）：发布政策/院校/考试通知
        path: 'notices',
        name: 'AdminNotices',
        component: () => import('../../features/admin/notice/AdminNoticePage.vue'),
        meta: { permission: PERMISSIONS.NOTICE_PUBLISH },
      },
    ],
  },
  {
    path: '/',
    // 兜底指到 /today；真正按权限挑落地页在 beforeEach 里做（那时权限快照已恢复）
    redirect: '/today',
    component: () => import('../layouts/MainLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      // ---- D1 路由壳：旧地址全部重定向到新主线，避免 404 与二次重定向链 ----
      {
        // 旧健康检查书签：直达最终地址，不经过 /chat 中转
        path: 'dashboard',
        redirect: '/learn/qa',
      },
      {
        path: 'chat',
        name: 'Chat',
        // SearchPage 通过 name:'Chat' 带 query 跳转（问 AI），重定向必须保留 name 与 query
        redirect: (to) => ({ path: '/learn/qa', query: to.query }),
      },
      {
        path: 'search',
        name: 'Search',
        redirect: (to) => ({ path: '/learn/docs', query: to.query }),
      },
      {
        path: 'files',
        name: 'File',
        redirect: (to) => ({ path: '/learn/files', query: to.query }),
      },
      {
        path: 'settings',
        name: 'StudySettings',
        redirect: (to) => ({ path: '/me', query: to.query }),
      },
      // ---- 两条「旧地址不重定向」的例外：保留真实页面，理由见 PR 说明 ----
      // 1) /study-plans：通知 actionPath 仍大量指向它，今日页也还没接管学习计划；
      // 2) /persona：桌宠点击与「去打卡」都靠它进入，且打卡靠 ?checkin=1 开弹窗。
      // 直接重定向会让已验收功能失去入口（/me 目前没有 persona 分区、不读 tab 参数）。
      // 待今日页接管学习计划、/me 具备 persona 分区后，再按手册 §4.2 切回重定向。
      {
        path: 'study-plans',
        name: 'StudyPlan',
        component: () => import('../../features/studyplan/StudyPlanPage.vue'),
        meta: { title: '学习计划', permission: [...STUDY_PLAN_PERMISSIONS] },
      },
      {
        path: 'recommendations',
        name: 'Recommendations',
        // 保留原 query，并统一带上 rail=1（答疑页右栏推荐）
        redirect: (to) => ({ path: '/learn/qa', query: { ...to.query, rail: '1' } }),
      },
      {
        path: 'persona',
        name: 'Persona',
        component: () => import('../../features/persona/PersonaPage.vue'),
        meta: { title: 'AI 伴学', permission: PERMISSIONS.PERSONA_VIEW },
      },
      // ---- 新主线路由：已完成页面复用现有组件，未完成页面挂统一占位组件 ----
      {
        path: 'today',
        name: 'Today',
        component: () => import('../../features/today/TodayPage.vue'),
        meta: { title: '今日', permission: TODAY_PERMISSION },
      },
      {
        path: 'learn/qa',
        name: 'LearnQA',
        component: () => import('../../features/chat/ChatPage.vue'),
        meta: { title: '答疑' },
      },
      {
        path: 'learn/docs',
        name: 'LearnDocs',
        component: () => import('../../features/search/SearchPage.vue'),
        meta: { title: '资料' },
      },
      {
        path: 'learn/bank',
        name: 'LearnBank',
        // 题库是内容池，不是学生功能；旧书签统一回到学生“刷题”入口。
        redirect: '/practice',
        meta: { title: '刷题练习' },
      },
      {
        path: 'learn/files',
        name: 'LearnFiles',
        // 原始文件管理表只保留给管理后台，学生附件放在答疑会话内。
        redirect: '/learn/docs',
        meta: { title: '资料' },
      },
      {
        path: 'practice',
        name: 'PracticeHome',
        component: () => import('../../features/practice/PracticeHomePage.vue'),
        meta: { title: '刷题练习', permission: PERMISSIONS.QUESTION_VIEW },
      },
      {
        path: 'practice/wrong',
        name: 'PracticeWrong',
        component: () => import('../../features/wrongbook/WrongBookPage.vue'),
        meta: { title: '错题本' },
      },
      {
        path: 'practice/bank/:subject',
        name: 'PracticeBank',
        component: () => import('../../features/practice/PracticeBankPage.vue'),
        meta: { title: '题库练习', permission: PERMISSIONS.QUESTION_VIEW },
      },
      {
        path: 'practice/question/:questionId',
        name: 'PracticeQuestion',
        component: () => import('../../features/practice/QuestionPracticePage.vue'),
        meta: { title: '做题', permission: PERMISSIONS.QUESTION_VIEW },
      },
      {
        path: 'practice/mock',
        name: 'PracticeMock',
        component: () => import('../../features/mockexam/MockExamHomePage.vue'),
        meta: { title: '模考', permission: MOCK_PERMISSION },
      },
      {
        path: 'practice/mock/:paperId',
        name: 'PracticeMockPaper',
        component: () => import('../../features/mockexam/MockExamTakingPage.vue'),
        meta: { title: '模考答题', permission: MOCK_PERMISSION },
      },
      {
        path: 'practice/mock/:paperId/report',
        name: 'PracticeMockReport',
        component: () => import('../../features/mockexam/MockExamReportPage.vue'),
        meta: { title: '模考报告', permission: MOCK_PERMISSION },
      },
      {
        path: 'practice/interview',
        name: 'PracticeInterview',
        component: () => import('../../features/interview/InterviewHomePage.vue'),
        meta: { title: '复试训练', permission: INTERVIEW_PERMISSION },
      },
      {
        path: 'practice/interview/:sessionId',
        name: 'PracticeInterviewSession',
        component: () => import('../../features/interview/InterviewSessionPage.vue'),
        meta: { title: '复试会话', permission: INTERVIEW_PERMISSION },
      },
      {
        path: 'report',
        name: 'Report',
        component: () => import('../../features/report/ReportPage.vue'),
        meta: { title: '报告' },
      },
      {
        // 择校列表（报告下的二级入口）
        path: 'report/schools',
        name: 'ReportSchools',
        component: () => import('../../features/school/SchoolListPage.vue'),
        meta: { title: '择校对比', permission: SCHOOL_PERMISSION },
      },
      {
        // 院校维度详情（列表点进来）：school.id
        path: 'report/schools/school/:schoolId',
        name: 'ReportSchool',
        component: () => import('../../features/school/SchoolDetailPage.vue'),
        meta: { title: '院校详情', permission: SCHOOL_PERMISSION },
      },
      {
        // deepLink SCHOOL 落点（V1.1 §4）：school_major.id
        path: 'report/schools/:schoolMajorId',
        name: 'ReportSchoolDetail',
        component: () => import('../../features/school/SchoolDetailPage.vue'),
        meta: { title: '院校专业详情', permission: SCHOOL_PERMISSION },
      },
      {
        // 资讯与提醒（报告下二级入口）：?tab=calendar 直达日历，?notice=12 直达详情
        path: 'notices',
        name: 'Notices',
        component: () => import('../../features/noticecalendar/NoticePage.vue'),
        meta: { title: '资讯提醒', permission: PERMISSIONS.NOTICE_VIEW },
      },
      {
        path: 'me',
        name: 'Me',
        component: () => import('../../features/settings/StudySettingsPage.vue'),
        meta: { title: '我' },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('../NotFoundPage.vue'),
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

/**
 * 全局路由守卫：按 adminScope 分流到后台 / 学生端 Store。
 * - 未登录跳对应登录页；刷新时对应 loadCurrentUser 恢复权限快照。
 * - 后台只校验具体权限码，准入要求任意 admin:* 权限，不硬编码 SYSTEM_ADMIN。
 */
router.beforeEach(async (to) => {
  const isAdminScope = to.meta.adminScope === true
  const requiresAuth = to.meta.requiresAuth !== false

  if (!requiresAuth) {
    return true
  }

  const adminStore = isAdminScope ? useAdminAuthStore() : null
  const userStore = useAuthStore()

  if (isAdminScope) {
    if (!adminStore?.token) {
      // 学生误闯后台 → 403；若学生账号本身带 admin:* 权限，引导去后台登录页换后台令牌
      if (userStore.token) {
        if (!userStore.userId) {
          await userStore.loadCurrentUser().catch(() => undefined)
        }
        if (hasAdminScope(userStore.permissions)) {
          return { name: 'AdminLogin', query: { redirect: to.fullPath } }
        }
        return { name: 'Forbidden' }
      }
      return { name: 'AdminLogin', query: { redirect: to.fullPath } }
    }

    try {
      if (!adminStore.userId) {
        await adminStore.loadCurrentUser()
      }
    } catch {
      adminStore.clearAuth()
      return { name: 'AdminLogin', query: { redirect: to.fullPath } }
    }

    const decision = decideAccess({
      scope: 'admin',
      token: adminStore.token,
      loaded: adminStore.userId !== null,
      permissions: adminStore.permissions,
      requiredPermission: to.meta.permission,
    })

    if (decision.type === 'forbidden') {
      return { name: 'Forbidden' }
    }
    return true
  }

  if (!userStore.token) {
    return { name: 'Login', query: { redirect: to.fullPath } }
  }

  try {
    if (!userStore.userId) {
      await userStore.loadCurrentUser()
    }
  } catch {
    userStore.clearAuth()
    return { name: 'Login', query: { redirect: to.fullPath } }
  }

  // 根路径：按当前权限挑默认落地页（今日 → 答疑 → 403），不再统一送旧地址。
  // '/' 的静态 redirect 会先把目标改写成 /today，所以这里同时看 redirectedFrom。
  if (to.path === '/' || to.redirectedFrom?.path === '/') {
    const landing = resolveLandingPath(userStore.permissions)
    if (landing !== to.path) {
      return landing
    }
  }

  const decision = decideAccess({
    scope: 'user',
    token: userStore.token,
    loaded: userStore.userId !== null,
    permissions: userStore.permissions,
    roles: userStore.roles,
    requiredPermission: to.meta.permission,
    requiredRoles: to.meta.roles,
  })

  if (decision.type === 'forbidden') {
    return { name: 'Forbidden' }
  }

  return true
})

/** 401（Token 失效）统一跳登录页：后台 401 只回后台登录，学生 401 回学生登录 */
window.addEventListener(UNAUTHORIZED_EVENT, (event) => {
  const detail = (event as CustomEvent<UnauthorizedDetail>).detail
  const scope = detail?.scope === 'admin' ? 'admin' : 'user'

  if (scope === 'admin') {
    useAdminAuthStore().clearAuth()
    const current = router.currentRoute.value
    if (current.name === 'AdminLogin') return
    void router.replace({
      name: 'AdminLogin',
      query: current.fullPath.startsWith('/admin') ? { redirect: current.fullPath } : {},
    })
    return
  }

  const current = router.currentRoute.value
  if (current.name === 'Login') return
  void router.replace({ name: 'Login', query: { redirect: current.fullPath } })
})

export default router
export { routes }
