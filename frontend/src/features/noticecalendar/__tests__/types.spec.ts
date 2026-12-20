import { describe, expect, it } from 'vitest'
import { calendarNodeStatus, daysUntil } from '../types'

const NOW = Date.parse('2026-12-19T12:00:00+08:00')

describe('考试日历节点状态', () => {
  it('结束日期已过时标记为已完成', () => {
    expect(
      calendarNodeStatus(
        { startDate: '2026-10-15', endDate: '2026-10-24' },
        NOW,
      ),
    ).toBe('completed')
  })

  it('今天处于起止日期区间内时标记为进行中', () => {
    expect(
      calendarNodeStatus(
        { startDate: '2026-12-18', endDate: '2026-12-20' },
        NOW,
      ),
    ).toBe('current')
    expect(
      calendarNodeStatus({ startDate: '2026-12-19', endDate: null }, NOW),
    ).toBe('current')
  })

  it('未来节点和待定日期节点标记为未开始', () => {
    expect(
      calendarNodeStatus(
        { startDate: '2027-09-15', endDate: '2027-09-15' },
        NOW,
      ),
    ).toBe('upcoming')
    expect(calendarNodeStatus({ startDate: null, endDate: null }, NOW)).toBe('upcoming')
  })

  it('倒计时按北京时间自然日计算', () => {
    expect(daysUntil('2026-12-20', NOW)).toBe(1)
    expect(daysUntil('2026-10-15', NOW)).toBeLessThan(0)
  })
})
