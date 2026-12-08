/**
 * 数字人接口适配层
 *
 * 统一走 shared/api/request.ts（自带 /api/v1 前缀与 Token），不新建 axios 实例。
 *
 * 为什么这里有一层 adapt：
 * 成员 A 的接口总册 1.2 规定 JSON 字段为 snake_case（voice_enabled / avatar_key / study_minutes），
 * 而 B 文档冻结的前端类型是 camelCase。两边都合法，转换只在本文件做一次，
 * 组件与 Store 永远拿到干净的 camelCase，同时兼容后端将来改成 camelCase。
 */

import { ApiError, createIdempotencyKey, get, post, put } from '../../../shared/api/request'
import {
  getPersonaMockScenario,
  isMockCheckedIn,
  isPersonaMockEnabled,
  mockCheckin,
  mockOverview,
  mockSaveSettings,
  mockSettings,
} from '../mock/persona.mock'
import {
  PERSONA_LOCAL_SETTINGS_KEY,
  type CheckinDay,
  type CheckinMood,
  type CheckinPayload,
  type CheckinResult,
  type PersonaMode,
  type PersonaOverview,
  type PersonaSettings,
} from '../types'

/** 前缀 /api/v1 由 request.ts 携带；打卡路径以成员 A 的《数据表设计》第 7 节为准 */
export const PERSONA_PATHS = {
  settings: '/persona/settings',
  overview: '/persona/overview',
  checkin: '/persona/checkins',
  checkins: '/persona/checkins',
} as const

/** 500/网络异常统一口径，页面据此决定是否显示重试 */
function mockServiceError(): ApiError {
  return new ApiError({
    message: '数字人服务暂时不可用，请稍后重试',
    code: 90000,
    httpStatus: 500,
  })
}

/* ══════════════════════════════════════════════════════════════
 * 一、字段归一（snake_case / camelCase / 0-1 布尔都能吃）
 * ══════════════════════════════════════════════════════════════ */

function readField(record: Record<string, unknown>, keys: readonly string[]): unknown {
  for (const key of keys) {
    if (record[key] !== undefined && record[key] !== null) return record[key]
  }
  return undefined
}

function toBool(value: unknown, fallback: boolean): boolean {
  if (typeof value === 'boolean') return value
  if (typeof value === 'number') return value !== 0
  if (typeof value === 'string') return value === '1' || value.toLowerCase() === 'true'
  return fallback
}

function toNumber(value: unknown, fallback: number): number {
  const parsed = typeof value === 'string' ? Number(value) : value
  return typeof parsed === 'number' && Number.isFinite(parsed) ? parsed : fallback
}

function toText(value: unknown, fallback = ''): string {
  return typeof value === 'string' && value ? value : fallback
}

/** 后端存小写、B 文档写大写，两种都接受，统一转小写 */
export function normalizePersonaMode(value: unknown, fallback: PersonaMode = 'gentle'): PersonaMode {
  const text = typeof value === 'string' ? value.toLowerCase() : ''
  if (text === 'scholar' || text === 'gentle' || text === 'strict') return text
  return fallback
}

export function normalizeCheckinMood(value: unknown, fallback: CheckinMood = 'good'): CheckinMood {
  const text = typeof value === 'string' ? value.toLowerCase() : ''
  if (text === 'great' || text === 'good' || text === 'normal' || text === 'low') return text
  return fallback
}

/* ══════════════════════════════════════════════════════════════
 * 二、本地兜底字段
 * V27 的 persona_setting 只有 voice_enabled，没有 auto_read / auto_move_enabled / speech_rate。
 * 在成员 A 补列之前，这三个值存本地，保证「关掉自动巡游后刷新不会自己打开」。
 * ══════════════════════════════════════════════════════════════ */

type LocalSettings = Pick<PersonaSettings, 'autoRead' | 'autoMoveEnabled' | 'speechRate'>

function readLocalSettings(): Partial<LocalSettings> {
  if (typeof localStorage === 'undefined') return {}
  try {
    const raw = localStorage.getItem(PERSONA_LOCAL_SETTINGS_KEY)
    if (!raw) return {}
    const parsed = JSON.parse(raw) as Record<string, unknown>
    const result: Partial<LocalSettings> = {}
    if (typeof parsed.autoRead === 'boolean') result.autoRead = parsed.autoRead
    if (typeof parsed.autoMoveEnabled === 'boolean') result.autoMoveEnabled = parsed.autoMoveEnabled
    const rate = toNumber(parsed.speechRate, NaN)
    if (Number.isFinite(rate)) result.speechRate = clampSpeechRate(rate)
    return result
  } catch {
    return {}
  }
}

function writeLocalSettings(patch: Partial<LocalSettings>): void {
  if (typeof localStorage === 'undefined') return
  const merged = { ...readLocalSettings(), ...patch }
  try {
    localStorage.setItem(PERSONA_LOCAL_SETTINGS_KEY, JSON.stringify(merged))
  } catch {
    // 隐私模式或配额满：本地偏好存不下不影响主流程
  }
}

export function clampSpeechRate(rate: number): number {
  if (!Number.isFinite(rate)) return 1
  return Math.min(2, Math.max(0.5, Number(rate.toFixed(2))))
}

/* ══════════════════════════════════════════════════════════════
 * 三、适配器
 * ══════════════════════════════════════════════════════════════ */

export function adaptSettings(raw: unknown): PersonaSettings {
  const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  const local = readLocalSettings()
  return {
    mode: normalizePersonaMode(readField(record, ['mode', 'persona_mode', 'personaMode'])),
    voiceEnabled: toBool(readField(record, ['voiceEnabled', 'voice_enabled']), true),
    autoRead: toBool(readField(record, ['autoRead', 'auto_read']), local.autoRead ?? false),
    autoMoveEnabled: toBool(
      readField(record, ['autoMoveEnabled', 'auto_move_enabled']),
      local.autoMoveEnabled ?? true,
    ),
    speechRate: clampSpeechRate(
      toNumber(readField(record, ['speechRate', 'speech_rate']), local.speechRate ?? 1),
    ),
    avatarKey: toText(readField(record, ['avatarKey', 'avatar_key']), 'avatar_01'),
  }
}

export function adaptOverview(raw: unknown): PersonaOverview {
  const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  return {
    settings: adaptSettings(record.settings),
    greeting: toText(readField(record, ['greeting', 'greeting_text'])),
    todayCheckedIn: toBool(readField(record, ['todayCheckedIn', 'today_checked_in']), false),
    currentStreakDays: toNumber(readField(record, ['currentStreakDays', 'current_streak_days']), 0),
    weekCheckinCount: toNumber(readField(record, ['weekCheckinCount', 'week_checkin_count']), 0),
    todayTaskCount: toNumber(readField(record, ['todayTaskCount', 'today_task_count']), 0),
    completedTaskCount: toNumber(
      readField(record, ['completedTaskCount', 'completed_task_count']),
      0,
    ),
    overdueTaskCount: toNumber(readField(record, ['overdueTaskCount', 'overdue_task_count']), 0),
    estimatedStudyMinutes: toNumber(
      readField(record, ['estimatedStudyMinutes', 'estimated_study_minutes']),
      0,
    ),
  }
}

export function adaptCheckinResult(raw: unknown, payload: CheckinPayload): CheckinResult {
  const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  return {
    checkinDate: toText(
      readField(record, ['checkinDate', 'checkin_date']),
      new Date().toISOString().slice(0, 10),
    ),
    checkedIn: toBool(readField(record, ['checkedIn', 'checked_in']), true),
    studyMinutes: toNumber(
      readField(record, ['studyMinutes', 'study_minutes', 'study_duration']),
      payload.studyMinutes ?? 0,
    ),
    mood: normalizeCheckinMood(readField(record, ['mood']), payload.mood),
    currentStreakDays: toNumber(readField(record, ['currentStreakDays', 'current_streak_days']), 0),
    encouragement: toText(readField(record, ['encouragement', 'message'])),
  }
}

/** 打卡请求体按接口总册 1.2 走 snake_case；note / mood 需成员 A 在 V27 补列 */
export function buildCheckinBody(payload: CheckinPayload): Record<string, unknown> {
  const body: Record<string, unknown> = { mood: payload.mood }
  if (payload.studyMinutes !== undefined) body.study_minutes = payload.studyMinutes
  if (payload.note) body.note = payload.note
  return body
}

/* ══════════════════════════════════════════════════════════════
 * 四、请求函数
 * ══════════════════════════════════════════════════════════════ */

export async function fetchPersonaOverview(): Promise<PersonaOverview> {
  if (isPersonaMockEnabled()) {
    if (getPersonaMockScenario() === 'error') throw mockServiceError()
    return mockOverview()
  }
  return adaptOverview(await get<unknown>(PERSONA_PATHS.overview))
}

export async function fetchPersonaSettings(): Promise<PersonaSettings> {
  if (isPersonaMockEnabled()) {
    if (getPersonaMockScenario() === 'error') throw mockServiceError()
    return mockSettings()
  }
  return adaptSettings(await get<unknown>(PERSONA_PATHS.settings))
}

export async function savePersonaSettings(
  payload: Partial<PersonaSettings>,
): Promise<PersonaSettings> {
  const localPatch: Partial<LocalSettings> = {}
  if (payload.autoRead !== undefined) localPatch.autoRead = payload.autoRead
  if (payload.autoMoveEnabled !== undefined) localPatch.autoMoveEnabled = payload.autoMoveEnabled
  if (payload.speechRate !== undefined) localPatch.speechRate = clampSpeechRate(payload.speechRate)
  if (Object.keys(localPatch).length) writeLocalSettings(localPatch)

  if (isPersonaMockEnabled()) {
    if (getPersonaMockScenario() === 'error') throw mockServiceError()
    return mockSaveSettings(payload)
  }

  // 后端只有 mode / voice_enabled / avatar_key 三列，其余字段不下发，避免 400
  const body: Record<string, unknown> = {}
  if (payload.mode !== undefined) body.persona_mode = payload.mode
  if (payload.voiceEnabled !== undefined) body.voice_enabled = payload.voiceEnabled
  if (payload.avatarKey !== undefined) body.avatar_key = payload.avatarKey

  if (!Object.keys(body).length) return fetchPersonaSettings()
  return adaptSettings(await put<unknown>(PERSONA_PATHS.settings, body))
}

/** 打卡：POST /persona/checkins，带幂等键；重复打卡后端返回 409 */
export async function checkinToday(payload: CheckinPayload): Promise<CheckinResult> {
  if (isPersonaMockEnabled()) {
    if (getPersonaMockScenario() === 'error') throw mockServiceError()
    if (isMockCheckedIn() && getPersonaMockScenario() !== 'checked') {
      throw new ApiError({ message: '今天已打过卡', code: 409, httpStatus: 409 })
    }
    return mockCheckin(payload)
  }
  const result = await post<unknown>(PERSONA_PATHS.checkin, buildCheckinBody(payload), {
    headers: { 'Idempotency-Key': createIdempotencyKey() },
  })
  return adaptCheckinResult(result, payload)
}

/** 最近七天打卡（后端未提供时返回空数组，页面退化为「无记录」而不是报错） */
export async function fetchRecentCheckins(): Promise<CheckinDay[]> {
  if (isPersonaMockEnabled()) {
    if (getPersonaMockScenario() === 'error') throw mockServiceError()
    const today = new Date()
    return Array.from({ length: 7 }, (_, index) => {
      const date = new Date(today)
      date.setDate(today.getDate() - (6 - index))
      const key = date.toISOString().slice(0, 10)
      const checked = index < 6 ? index % 2 === 0 : mockOverview().todayCheckedIn
      return {
        date: key,
        checkedIn: checked,
        studyMinutes: checked ? 60 + index * 5 : 0,
      }
    })
  }
  try {
    const raw = await get<unknown>(PERSONA_PATHS.checkins, {
      params: { page_num: 1, page_size: 7, sort_by: 'checkin_date', sort_order: 'desc' },
    })
    const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
    const list = Array.isArray(record.list) ? record.list : Array.isArray(raw) ? raw : []
    return list.map((item) => {
      const row = (item ?? {}) as Record<string, unknown>
      return {
        date: toText(readField(row, ['checkinDate', 'checkin_date'])),
        checkedIn: true,
        studyMinutes: toNumber(readField(row, ['studyMinutes', 'study_minutes', 'study_duration']), 0),
        mood: row.mood ? normalizeCheckinMood(row.mood) : undefined,
      }
    })
  } catch {
    return []
  }
}