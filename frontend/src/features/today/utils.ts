/**
 * 今日页纯展示辅助函数。
 * 只做枚举→文案映射与降级判断，不计算薄弱度、不推断逾期（服务端已给布尔/分数）。
 */
import type { QuestionDifficulty, TodayOverview, TodayTaskStatus } from './types'

/** degraded 里放的是顶层字段名（V1.1 §3.3），命中则该分区显示"暂时未加载" */
export function isDegraded(overview: TodayOverview | null, field: keyof TodayOverview): boolean {
  return !!overview && overview.degraded.includes(field)
}

const TASK_STATUS_LABEL: Record<TodayTaskStatus, string> = {
  TODO: '待办',
  IN_PROGRESS: '进行中',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
}

/** 按枚举取文案；未知值返回原值，绝不据中文反推状态 */
export function taskStatusLabel(status: TodayTaskStatus): string {
  return TASK_STATUS_LABEL[status] ?? status
}

const DIFFICULTY_LABEL: Record<QuestionDifficulty, string> = {
  EASY: '简单',
  MEDIUM: '中等',
  HARD: '困难',
}

export function difficultyLabel(difficulty: QuestionDifficulty): string {
  return DIFFICULTY_LABEL[difficulty] ?? difficulty
}

/** 0~1 的分数按百分比展示，保留整数；服务端已保留两位小数，这里只做显示格式化 */
export function percent(score: number): string {
  return `${Math.round(score * 100)}%`
}
