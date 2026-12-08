// @vitest-environment jsdom
import { afterEach, describe, expect, it } from 'vitest'
import {
  adaptCheckinResult,
  adaptOverview,
  adaptSettings,
  buildCheckinBody,
  clampSpeechRate,
  normalizeCheckinMood,
  normalizePersonaMode,
} from '../api/persona.api'
import { PERSONA_LOCAL_SETTINGS_KEY } from '../types'

afterEach(() => {
  localStorage.clear()
})

describe('枚举归一', () => {
  it('后端小写与文档大写都能接受，统一成小写', () => {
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
  it('能吃 snake_case（接口总册规定）', () => {
    const settings = adaptSettings({
      persona_mode: 'scholar',
      voice_enabled: 1,
      avatar_key: 'avatar_02',
      auto_read: 0,
      auto_move_enabled: 1,
      speech_rate: 1.25,
    })
    expect(settings.mode).toBe('scholar')
    expect(settings.voiceEnabled).toBe(true)
    expect(settings.avatarKey).toBe('avatar_02')
    expect(settings.autoRead).toBe(false)
    expect(settings.autoMoveEnabled).toBe(true)
    expect(settings.speechRate).toBe(1.25)
  })

  it('也能吃 camelCase（B 文档冻结类型）', () => {
    const settings = adaptSettings({ mode: 'STRICT', voiceEnabled: false, avatarKey: 'avatar_01' })
    expect(settings.mode).toBe('strict')
    expect(settings.voiceEnabled).toBe(false)
  })

  it('后端缺字段时用本地兜底，保证关掉的自动巡游刷新后仍然关闭', () => {
    localStorage.setItem(
      PERSONA_LOCAL_SETTINGS_KEY,
      JSON.stringify({ autoMoveEnabled: false, autoRead: true, speechRate: 0.8 }),
    )
    const settings = adaptSettings({ persona_mode: 'gentle' })
    expect(settings.autoMoveEnabled).toBe(false)
    expect(settings.autoRead).toBe(true)
    expect(settings.speechRate).toBe(0.8)
  })

  it('空数据返回安全默认值', () => {
    const settings = adaptSettings(null)
    expect(settings.mode).toBe('gentle')
    expect(settings.voiceEnabled).toBe(true)
    expect(settings.avatarKey).toBe('avatar_01')
  })
})

describe('adaptOverview / adaptCheckinResult', () => {
  it('概览字段按 snake_case 解析，缺失按 0', () => {
    const overview = adaptOverview({
      settings: { persona_mode: 'scholar' },
      greeting: '早上好',
      today_checked_in: true,
      current_streak_days: 4,
      week_checkin_count: 3,
      today_task_count: 3,
      completed_task_count: 1,
      overdue_task_count: 1,
      estimated_study_minutes: 135,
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

describe('请求体', () => {
  it('打卡请求体走 snake_case，空字段不下发', () => {
    expect(buildCheckinBody({ mood: 'good', studyMinutes: 75 })).toEqual({
      mood: 'good',
      study_minutes: 75,
    })
    expect(buildCheckinBody({ mood: 'great' })).toEqual({ mood: 'great' })
  })

  it('语速夹在 0.5 ~ 2 之间', () => {
    expect(clampSpeechRate(5)).toBe(2)
    expect(clampSpeechRate(0.1)).toBe(0.5)
    expect(clampSpeechRate(Number.NaN)).toBe(1)
  })
})