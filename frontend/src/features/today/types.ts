/**
 * 今日页 DTO 类型 —— 逐字冻结自《契约_今日页DTO冻结与公共底座_V1.1》第 3 节。
 * 字段不自行改名、不增删；时间统一带时区 ISO-8601 string，纯日期 yyyy-MM-dd，
 * 分数两位小数；列表空为 []，对象无数据为 null（V1.1 §3.3）。
 */

/**
 * DeepLink 采用组长维护的共享协议（shared/deeplink.ts，V1.0 §3 唯一结构），
 * 不在本文件重复定义；re-export 仅为保持本 feature 内部引用路径不变。
 */
import type { DeepLink } from '../../shared/deeplink'
export type { DeepLink, DeepLinkType } from '../../shared/deeplink'

/** 目标院校（user.targetSchool） */
export interface TodayTargetSchool {
  schoolMajorId: number | null
  schoolName: string | null
  majorName: string | null
  /** "101|201|301|408" */
  examSubjects: string | null
}

export interface TodayUser {
  userId: number
  nickname: string
  targetSchool: TodayTargetSchool | null
}

export interface TodayMilestone {
  id: number
  stage: string
  title: string
  date: string
  daysLeft: number
}

export interface TodayCountdown {
  examDate: string | null
  daysUntilExam: number | null
  nearestMilestone: TodayMilestone | null
}

export interface TodayPersona {
  mode: string
  greeting: string
  mood: string
  speak: boolean
}

/** 任务状态沿用既有枚举，不使用 DOING/DONE/SKIPPED */
export type TodayTaskStatus = 'TODO' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED'

export interface TodayTask {
  id: number
  title: string
  subject: string
  estimatedMinutes: number
  status: TodayTaskStatus
  overdue: boolean
  priority: number
  version: number
  knowledgePointId: number | null
  questionId: number | null
  sourceType: string | null
  deepLink: DeepLink | null
}

export interface TodayPlanSummary {
  completedTasks: number
  totalTasks: number
  studyMinutes: number
  streakDays: number
}

export interface TodayPlan {
  planId: number
  planDate: string
  title: string
  summary: TodayPlanSummary
  tasks: TodayTask[]
}

export interface WeakKnowledgePoint {
  knowledgePointId: number
  name: string
  subject: string
  /** 0~1，两位小数 */
  masteryScore: number
  weaknessLabel: string
  wrongCount7d: number
  /** 带时区；无数据为 null */
  lastEventAt: string | null
  deepLink: DeepLink
}

export type QuestionDifficulty = 'EASY' | 'MEDIUM' | 'HARD'

export interface ReviewQuestion {
  questionId: number
  /** ≤80 字 */
  stemPreview: string
  knowledgePointId: number | null
  difficulty: QuestionDifficulty
  lastWrongAt: string
  deepLink: DeepLink
}

export interface TodayRecommendation {
  id: number
  type: string
  title: string
  reason: string
  reasonTags: string[]
  /** 0~1，两位小数 */
  score: number
  estimatedMinutes: number
  knowledgePointId: number | null
  questionId: number | null
  deepLink: DeepLink | null
}

export interface RecentChat {
  conversationId: number
  /** ≤50 字 */
  lastMessagePreview: string
  updatedAt: string
  deepLink: DeepLink | null
}

export interface TodayNotice {
  id: number
  category: 'CALENDAR' | 'NOTICE'
  title: string
  date: string
  daysLeft: number
}

export interface TodayBadges {
  unreadNotifications: number
  dueToday: number
  overdue: number
}

/** GET /api/v1/today/overview 顶层响应（已由公共请求层解包 data） */
export interface TodayOverview {
  serverTime: string
  user: TodayUser
  countdown: TodayCountdown | null
  persona: TodayPersona | null
  todayPlan: TodayPlan | null
  weakKnowledgePoints: WeakKnowledgePoint[]
  reviewQuestions: ReviewQuestion[]
  recommendations: TodayRecommendation[]
  recentChat: RecentChat | null
  notices: TodayNotice[]
  badges: TodayBadges
  /** 放降级分区的顶层字段名，如 ["notices"] */
  degraded: string[]
}
