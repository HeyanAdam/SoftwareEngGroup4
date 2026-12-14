// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import {
  adaptCheckinResult,
  adaptOverview,
  adaptSettings,
  buildCheckinBody,
  clampSpeechRate,
  normalizeCheckinMood,
  normalizePersonaMode,
  toDateKey,
} from '../api/persona.api'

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
  it('按 PersonaSettingsVO 的 camelCase 解析', () => {
    const settings = adaptSettings({
      mode: 'SCHOLAR',
      voiceEnabled: true,
      avatarStyle: 'DEFAULT',
      autoRead: false,
      autoMoveEnabled: true,
      speechRate: 1.25,
    })
    expect(settings.mode).toBe('scholar')
    expect(settings.voiceEnabled).toBe(true)
    expect(settings.autoRead).toBe(false)
    expect(settings.autoMoveEnabled).toBe(true)
    expect(settings.speechRate).toBe(1.25)
    expect(settings.avatarKey).toBe('student_hiyori')
  })

  it('avatarStyle 未知取值回落到 student_hiyori，不把脏值透给模型层', () => {
    const settings = adaptSettings({ avatarStyle: 'SOMETHING_NEW' })
    expect(settings.avatarKey).toBe('student_hiyori')
  })

  it('语速越界自动夹到 0.70~1.30', () => {
    expect(adaptSettings({ speechRate: 3 }).speechRate).toBe(1.3)
    expect(adaptSettings({ speechRate: 0.2 }).speechRate).toBe(0.7)
  })

  it('空数据返回与服务端一致的默认值', () => {
    const settings = adaptSettings(null)
    expect(settings.mode).toBe('gentle')
    expect(settings.voiceEnabled).toBe(true)
    expect(settings.autoRead).toBe(false)
    expect(settings.autoMoveEnabled).toBe(true)
    expect(settings.speechRate).toBe(0.95)
    expect(settings.avatarKey).toBe('student_hiyori')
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
})

describe('请求体与日期', () => {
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

  it('日期键用本地时区，不会因 UTC 跨天错一天', () => {
    expect(toDateKey(new Date(2026, 11, 9, 0, 30))).toBe('2026-12-09')
  })
})
