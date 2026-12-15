import { describe, expect, it } from 'vitest'
import { difficultyLabel, isDegraded, percent, taskStatusLabel } from '../utils'
import type { TodayOverview } from '../types'

/** 构造一个满足 DTO 的最小 overview，degraded 可注入 */
function overviewWithDegraded(degraded: string[]): TodayOverview {
  return {
    serverTime: '2026-12-15T20:00:00+08:00',
    user: { userId: 1, nickname: 'u', targetSchool: null },
    countdown: null,
    persona: null,
    todayPlan: null,
    weakKnowledgePoints: [],
    reviewQuestions: [],
    recommendations: [],
    recentChat: null,
    notices: [],
    badges: { unreadNotifications: 0, dueToday: 0, overdue: 0 },
    degraded,
  }
}

describe('isDegraded（V1.1 §3.3 降级分区）', () => {
  it('degraded 含字段名时该分区判定为降级', () => {
    const o = overviewWithDegraded(['notices', 'weakKnowledgePoints'])
    expect(isDegraded(o, 'notices')).toBe(true)
    expect(isDegraded(o, 'weakKnowledgePoints')).toBe(true)
  })

  it('未命中的分区不降级', () => {
    const o = overviewWithDegraded(['notices'])
    expect(isDegraded(o, 'todayPlan')).toBe(false)
  })

  it('overview 为 null 时不降级', () => {
    expect(isDegraded(null, 'notices')).toBe(false)
  })
})

describe('枚举展示映射（按枚举取文案，不用中文反推状态）', () => {
  it('任务状态映射', () => {
    expect(taskStatusLabel('TODO')).toBe('待办')
    expect(taskStatusLabel('COMPLETED')).toBe('已完成')
  })

  it('难度映射', () => {
    expect(difficultyLabel('EASY')).toBe('简单')
    expect(difficultyLabel('HARD')).toBe('困难')
  })
})

describe('percent（0~1 分数展示）', () => {
  it('按百分比展示', () => {
    expect(percent(0.32)).toBe('32%')
    expect(percent(0.86)).toBe('86%')
  })
})
