import type { UserNotification } from '../../notification/types'
import type { PersonaSettings, PersonaSpeechState } from '../types'

export const REMINDER_COOLDOWN_MS = 30_000

const PET_REMINDER_TYPES = new Set<UserNotification['type']>([
  'TASK_DUE',
  'TASK_OVERDUE',
  'DAILY_PLAN',
  'EXAM_MILESTONE',
])

const SPEAKABLE_REMINDER_TYPES = new Set<UserNotification['type']>([
  'TASK_DUE',
  'TASK_OVERDUE',
  'EXAM_MILESTONE',
])

export interface SpeechEnvironment {
  supported: boolean
  pageVisible: boolean
  inputFocused: boolean
  draftHasText: boolean
  speechState: PersonaSpeechState
  manualReading: boolean
  now: number
  lastReminderSpokenAt: number
}

export function isPersonaReminder(notification: UserNotification | null | undefined): notification is UserNotification {
  return Boolean(notification && PET_REMINDER_TYPES.has(notification.type))
}

export function shouldSpeakReminder(notification: UserNotification): boolean {
  return SPEAKABLE_REMINDER_TYPES.has(notification.type)
}

export function reminderSpeechText(notification: UserNotification): string {
  const title = notification.title.trim()
  const content = notification.content.trim()
  if (!title) return content
  if (!content || content === title) return title
  return `${title}。${content}`
}

export function isEditableTarget(target: EventTarget | null): boolean {
  if (typeof HTMLElement === 'undefined' || !(target instanceof HTMLElement)) return false
  if (target.isContentEditable) return true
  return Boolean(target.closest('input, textarea, select, [contenteditable="true"]'))
}

function speechAllowed(settings: PersonaSettings | null, env: SpeechEnvironment): boolean {
  return Boolean(
    settings?.voiceEnabled
    && settings.autoRead
    && env.supported
    && env.pageVisible
    && env.speechState === 'idle'
    && !env.manualReading,
  )
}

/**
 * AI 回答由用户刚刚主动发送触发。输入框仍聚焦但草稿为空时不拦截；
 * 一旦用户已经输入下一条草稿，就停止自动朗读，避免打断。
 */
export function shouldAutoReadAnswer(
  settings: PersonaSettings | null,
  env: SpeechEnvironment,
): boolean {
  if (!speechAllowed(settings, env)) return false
  return !(env.inputFocused && env.draftHasText)
}

/** 主动提醒比 AI 回答更克制：编辑控件聚焦、页面不可见、非空闲和冷却期内都不播。 */
export function shouldAutoSpeakReminder(
  notification: UserNotification,
  settings: PersonaSettings | null,
  env: SpeechEnvironment,
): boolean {
  if (!shouldSpeakReminder(notification) || !speechAllowed(settings, env)) return false
  if (env.inputFocused) return false
  return env.now - env.lastReminderSpokenAt >= REMINDER_COOLDOWN_MS
}
