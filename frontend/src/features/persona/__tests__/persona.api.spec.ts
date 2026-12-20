// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  adaptCheckinResult,
  adaptOverview,
  adaptSettings,
  buildCheckinBody,
  clampSpeechRate,
  normalizeCheckinMood,
  normalizePersonaMode,
} from '../api/persona.api'

afterEach(() => {
  vi.useRealTimers()
})

describe('枚举归一', () => {
  it('后端大写与文档写法都能接受，统一成小写', () => {
    expect(normalizePersonaMode('SCHOLAR')).toBe('scholar')
    expect(normalizePersonaMode('gentle')).toBe('gentle')
    expect(normalizePersonaMode('Strict')).toBe('strict')
  })

  it('非法值退回默认，不抛错', () => {
    expect(normalizePersonaMode(undefined)).toBe('gentle')
    expect(normalizePersonaMode('xxx')).toBe('gentle')
    expect(normalizePersonaMode('xxx', 'strict')).toBe('strict')
  })

  it('情绪枚举同样兼容大小写', () => {
    expect(normalizeCheckinMood('GREAT')).toBe('great')
    expect(normalizeCheckinMood('low')).toBe('low')
    expect(normalizeCheckinMood(undefined)).toBe('good')
  })
})

describe('adaptSettings 字段归一', () => {
  it('按 PersonaSettingsVO 的 camelCase 解析，忽略未声明的多余字段', () => {
    const settings = adaptSettings({
      mode: 'SCHOLAR',
      voiceEnabled: true,
      avatarStyle: 'DEFAULT',
      autoRead: false,
      autoMoveEnabled: true,
      speechRate: 1.25,
    })
    expect(settings).toEqual({
      mode: 'scholar',
      voiceEnabled: true,
      autoRead: false,
      speechRate: 1.25,
    })
  })

  it('语速越界自动夹到 0.70~1.30', () => {
    expect(adaptSettings({ speechRate: 3 }).speechRate).toBe(1.3)
    expect(adaptSettings({ speechRate: 0.2 }).speechRate).toBe(0.7)
  })

  it('空数据返回与服务端一致的默认值', () => {
    const settings = adaptSettings(null)
    expect(settings).toEqual({
      mode: 'gentle',
      voiceEnabled: true,
      autoRead: true,
      speechRate: 0.95,
    })
  })
})

describe('adaptOverview / adaptCheckinResult', () => {
  it('概览字段按 PersonaOverviewVO 解析，缺失按 0', () => {
    const overview = adaptOverview({
      settings: { mode: 'SCHOLAR' },
      greeting: '早上好',
      todayCheckedIn: true,
      currentStreakDays: 4,
      weekCheckinCount: 3,
      todayTaskCount: 3,
      completedTaskCount: 1,
      overdueTaskCount: 1,
      estimatedStudyMinutes: 135,
    })
    expect(overview.greeting).toBe('早上好')
    expect(overview.todayCheckedIn).toBe(true)
    expect(overview.currentStreakDays).toBe(4)
    expect(overview.estimatedStudyMinutes).toBe(135)
  })

  it('打卡结果缺字段时用请求体兜底', () => {
    const result = adaptCheckinResult({}, { mood: 'low', studyMinutes: 75 })
    expect(result.mood).toBe('low')
    expect(result.studyMinutes).toBe(75)
    expect(result.checkedIn).toBe(true)
  })

  it('打卡结果缺 checkinDate 时用本地日期，不用 UTC 日期', () => {
    vi.useFakeTimers()
    // 本地时间凌晨 1 点：UTC 日期仍是前一天
    vi.setSystemTime(new Date(2026, 0, 2, 1, 0, 0))
    const result = adaptCheckinResult({}, { mood: 'good' })
    expect(result.checkinDate).toBe('2026-01-02')
  })
})

describe('请求体与语速', () => {
  it('打卡请求体是 camelCase，mood 大写，空字段不下发', () => {
    expect(buildCheckinBody({ mood: 'good', studyMinutes: 75 })).toEqual({
      mood: 'GOOD',
      studyMinutes: 75,
    })
    expect(buildCheckinBody({ mood: 'great' })).toEqual({ mood: 'GREAT' })
  })

  it('语速夹在 0.70 ~ 1.30 之间，NaN 回到 0.95', () => {
    expect(clampSpeechRate(5)).toBe(1.3)
    expect(clampSpeechRate(0.1)).toBe(0.7)
    expect(clampSpeechRate(Number.NaN)).toBe(0.95)
  })
})
