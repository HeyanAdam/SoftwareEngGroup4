/** 资讯提醒模块类型（成员丁，契约 §6.3）。 */
import type { DeepLink } from '../../shared/deeplink'

export interface NoticePageResult<T> {
  items: T[]
  total: number
}

export interface CalendarItem {
  id: number
  year: number
  stage: string
  title: string
  startDate: string | null
  endDate: string | null
  content: string | null
  noticeId: number | null
}

export type CalendarNodeStatus = 'completed' | 'current' | 'upcoming'

export type NoticeCategory = 'POLICY' | 'SCHOOL' | 'EXAM'

export interface NoticeSummary {
  id: number
  title: string
  category: NoticeCategory
  schoolId: number | null
  schoolName: string | null
  summary: string | null
  publishAt: string | null
}

export interface NoticeDetail extends NoticeSummary {
  content: string | null
  /** 原文链接：真实通知必须能点回官方页面 */
  sourceUrl: string | null
  publishStatus: 'DRAFT' | 'PUBLISHED'
  updateTime: string | null
  /** 站内跳转：只有 SCHOOL 一种，必须先过 resolveDeepLink；政策类通知为 null */
  deepLink: DeepLink | null
}

export const CATEGORY_META: Record<NoticeCategory, { label: string; tone: string }> = {
  POLICY: { label: '政策', tone: 'policy' },
  SCHOOL: { label: '院校', tone: 'school' },
  EXAM: { label: '考试', tone: 'exam' },
}

/** 距离节点还有几天：当天 0、已过为负数，与后端 TodayNoticeItem.daysLeft 口径一致 */
export function daysUntil(date: string | null, nowMs: number = Date.now()): number | null {
  if (!date) return null
  const targetMs = Date.parse(`${date}T00:00:00+08:00`)
  if (Number.isNaN(targetMs)) return null
  // 以北京时间的「今天 0 点」为基准，避免浏览器时区把日期算偏一天
  const nowCst = new Date(nowMs + 8 * 3600 * 1000)
  const todayCstMs =
    Date.UTC(nowCst.getUTCFullYear(), nowCst.getUTCMonth(), nowCst.getUTCDate()) - 8 * 3600 * 1000
  return Math.round((targetMs - todayCstMs) / 86400000)
}

/** 时间轴节点状态：日期区间结束后为已完成，区间内为进行中，否则尚未开始。 */
export function calendarNodeStatus(
  item: Pick<CalendarItem, 'startDate' | 'endDate'>,
  nowMs: number = Date.now(),
): CalendarNodeStatus {
  if (!item.startDate) return 'upcoming'
  const effectiveEnd = item.endDate ?? item.startDate
  const endDays = daysUntil(effectiveEnd, nowMs)
  if (endDays !== null && endDays < 0) return 'completed'
  const startDays = daysUntil(item.startDate, nowMs)
  if (startDays !== null && startDays <= 0 && (endDays === null || endDays >= 0)) {
    return 'current'
  }
  return 'upcoming'
}

export function formatDate(value: string | null): string {
  if (!value) return '待定'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const pad = (n: number): string => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export function formatDateTime(value: string | null): string {
  if (!value) return '未发布'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const pad = (n: number): string => String(n).padStart(2, '0')
  return `${formatDate(value)} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}
