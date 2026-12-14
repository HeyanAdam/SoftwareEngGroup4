// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import type { UserNotification } from '../../notification/types'
import type { PersonaSettings } from '../types'
import {
  isEditableTarget,
  isPersonaReminder,
  REMINDER_COOLDOWN_MS,
  reminderSpeechText,
  shouldAutoReadAnswer,
  shouldAutoSpeakReminder,
  type SpeechEnvironment,
} from '../lib/speechPolicy'

const settings: PersonaSettings = {
  mode: 'gentle',
  voiceEnabled: true,
  autoRead: true,
  autoMoveEnabled: true,
  speechRate: 0.95,
  avatarKey: 'student_hiyori',
}

const env: SpeechEnvironment = {
  supported: true,
  pageVisible: true,
  inputFocused: false,
  draftHasText: false,
  speechState: 'idle',
  manualReading: false,
  now: 100_000,
  lastReminderSpokenAt: 0,
}

function notification(
  type: UserNotification['type'],
  patch: Partial<UserNotification> = {},
): UserNotification {
  return {
    id: 1,
    type,
    severity: 'WARNING',
    title: '任务即将截止',
    content: '请完成操作系统第三章。',
    actionPath: '/study-plans',
    read: false,
    createdAt: '2026-12-14T10:00:00+08:00',
    readAt: null,
    ...patch,
  }
}

describe('自动朗读策略', () => {
  it('开启语音与自动朗读且页面可见时自动朗读 AI 回答', () => {
    expect(shouldAutoReadAnswer(settings, env)).toBe(true)
  })

  it.each([
    ['语音关闭', { ...settings, voiceEnabled: false }, env],
    ['自动朗读关闭', { ...settings, autoRead: false }, env],
    ['浏览器不支持', settings, { ...env, supported: false }],
    ['页面不可见', settings, { ...env, pageVisible: false }],
    ['正在手动朗读', settings, { ...env, manualReading: true }],
    ['正在听写或思考', settings, { ...env, speechState: 'thinking' as const }],
    ['输入框聚焦且已有新草稿', settings, { ...env, inputFocused: true, draftHasText: true }],
  ])('%s 时不自动朗读回答', (_label, currentSettings, currentEnv) => {
    expect(shouldAutoReadAnswer(currentSettings, currentEnv)).toBe(false)
  })

  it('发送后输入框仍聚焦但草稿为空时允许朗读刚完成的回答', () => {
    expect(shouldAutoReadAnswer(settings, { ...env, inputFocused: true, draftHasText: false })).toBe(true)
  })
})

describe('主动提醒策略', () => {
  it.each(['TASK_DUE', 'TASK_OVERDUE', 'DAILY_PLAN', 'EXAM_MILESTONE'] as const)(
    '%s 进入桌宠提醒',
    (type) => {
      expect(isPersonaReminder(notification(type))).toBe(true)
    },
  )

  it('周报只留在通知中心，不驱动桌宠', () => {
    expect(isPersonaReminder(notification('WEEKLY_REPORT'))).toBe(false)
  })

  it('重要提醒在空闲、页面可见且无输入焦点时自动播报', () => {
    expect(shouldAutoSpeakReminder(notification('TASK_OVERDUE'), settings, env)).toBe(true)
  })

  it.each([
    ['普通每日计划', notification('DAILY_PLAN')],
    ['周报', notification('WEEKLY_REPORT')],
  ])('%s 不自动语音播报', (_label, current) => {
    expect(shouldAutoSpeakReminder(current, settings, env)).toBe(false)
  })

  it('输入框聚焦、页面隐藏或冷却期内不播报', () => {
    const current = notification('TASK_DUE')
    expect(shouldAutoSpeakReminder(current, settings, { ...env, inputFocused: true })).toBe(false)
    expect(shouldAutoSpeakReminder(current, settings, { ...env, pageVisible: false })).toBe(false)
    expect(
      shouldAutoSpeakReminder(current, settings, {
        ...env,
        lastReminderSpokenAt: env.now - REMINDER_COOLDOWN_MS + 1,
      }),
    ).toBe(false)
  })

  it('提醒文案包含标题和正文', () => {
    expect(reminderSpeechText(notification('TASK_DUE'))).toBe('任务即将截止。请完成操作系统第三章。')
  })

  it('只把输入控件和 contenteditable 识别为录入焦点', () => {
    expect(isEditableTarget(document.createElement('textarea'))).toBe(true)
    expect(isEditableTarget(document.createElement('div'))).toBe(false)
  })
})
