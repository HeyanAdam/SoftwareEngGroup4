/**
 * 报告页展示辅助函数（纯函数，便于单测）。
 * 只做状态文案/时间截断/最近记录筛选；掌握度排序与百分比仍在页面内。
 */
import { INTERVIEW_STATUS_TEXT, type InterviewSessionStatus } from '../interview/types'
import type { PaperListItem, PaperStatus } from '../mockexam/types'

/** 最近模考只展示已提交/已判分的卷子，草稿与答题中不展示；保持接口返回顺序 */
export function recentMockPapers(items: readonly PaperListItem[], limit = 3): PaperListItem[] {
  return items
    .filter((item) => item.status === 'SUBMITTED' || item.status === 'SCORED')
    .slice(0, limit)
}

const MOCK_STATUS_TEXT: Record<PaperStatus, string> = {
  CREATED: '待作答',
  ANSWERING: '答题中',
  SUBMITTED: '已提交',
  SCORED: '已判分',
}

export function mockPaperStatusLabel(status: PaperStatus): string {
  return MOCK_STATUS_TEXT[status] ?? status
}

export function mockPaperScoreLabel(paper: PaperListItem): string {
  return paper.score === null ? '未出分' : `${paper.score} 分`
}

export function interviewStatusLabel(status: InterviewSessionStatus): string {
  return INTERVIEW_STATUS_TEXT[status] ?? status
}

/** 后端时间是带时区 ISO 串；列表只展示到分钟，无值显示 — */
export function shortDateTime(value: string | null | undefined): string {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}
