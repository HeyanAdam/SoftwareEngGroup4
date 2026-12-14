/**
 * 数字人接口适配层
 *
 * 统一走 shared/api/request.ts（自带 /api/v1 前缀与 Token），不新建 axios 实例。
 *
 * 契约以成员 A 已合并的 PersonaController 为准（main @ 171cbca）：
 * - GET  /persona/settings       → { mode, voiceEnabled, autoRead, autoMoveEnabled, speechRate, avatarStyle }
 * - PUT  /persona/settings       → 同上，字段全部可空，空表示沿用原值
 * - GET  /persona/overview       → settings + greeting + 打卡/任务统计
 * - PUT  /persona/checkins/today → { studyMinutes, mood, note }，同一天重复提交是 upsert
 * - GET  /persona/checkins?from&to → CheckinVO[]（缺省最近 30 天，最长 92 天）
 *
 * 字段已经是 camelCase，不再需要 snake_case 兼容层；
 * 保留一层薄的 normalize 只做两件事：大小写归一（SCHOLAR→scholar、GREAT→great）
 * 和数值兜底（语速 0.70~1.30、统计缺省 0），避免脏数据直接进组件。
 */

import { ApiError, get, put } from '../../../shared/api/request'
import {
  getPersonaMockScenario,
  isPersonaMockEnabled,
  mockCheckin,
  mockOverview,
  mockSaveSettings,
  mockSettings,
} from '../mock/persona.mock'
import {
  type CheckinDay,
  type CheckinMood,
  type CheckinPayload,
  type CheckinResult,
  type PersonaMode,
  type PersonaOverview,
  type PersonaSettings,
} from '../types'

export const PERSONA_PATHS = {
  settings: '/persona/settings',
  overview: '/persona/overview',
  /** 打卡写：PUT 语义上是 upsert，天然幂等，不需要 Idempotency-Key */
  checkinToday: '/persona/checkins/today',
  /** 打卡读：?from&to，返回数组 */
  checkins: '/persona/checkins',
} as const

/** 后端当前只认 DEFAULT；前端将 DEFAULT 映射为校园青春学生 Hiyori */
export const DEFAULT_AVATAR_STYLE = 'DEFAULT'
const DEFAULT_AVATAR_KEY = 'student_hiyori'
const AVATAR_STYLE_TO_KEY: Record<string, string> = { DEFAULT: DEFAULT_AVATAR_KEY }
const KEY_TO_AVATAR_STYLE: Record<string, string> = {
  [DEFAULT_AVATAR_KEY]: DEFAULT_AVATAR_STYLE,
  avatar_01: DEFAULT_AVATAR_STYLE,
}

/** 语速合法区间，与 PersonaSettingsService.MIN/MAX_SPEECH_RATE 保持一致 */
export const MIN_SPEECH_RATE = 0.7
export const MAX_SPEECH_RATE = 1.3
/** 后端默认语速 */
export const DEFAULT_SPEECH_RATE = 0.95

function mockServiceError(): ApiError {
  return new ApiError({
    message: '数字人服务暂时不可用，请稍后重试',
    code: 90000,
    httpStatus: 500,
  })
}

/* ══════════════════════════════════════════════════════════════
 * 一、归一与小工具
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

/** 后端存大写 SCHOLAR / GENTLE / STRICT，前端内部统一小写 */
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

/** 语速夹在 0.70~1.30：超出范围后端会直接 400，前端先夹住再提交 */
export function clampSpeechRate(rate: number): number {
  if (!Number.isFinite(rate)) return DEFAULT_SPEECH_RATE
  return Math.min(MAX_SPEECH_RATE, Math.max(MIN_SPEECH_RATE, Number(rate.toFixed(2))))
}

function avatarStyleToKey(style: unknown): string {
  const text = typeof style === 'string' ? style.toUpperCase() : ''
  return AVATAR_STYLE_TO_KEY[text] ?? DEFAULT_AVATAR_KEY
}

/* ══════════════════════════════════════════════════════════════
 * 二、适配器
 * ══════════════════════════════════════════════════════════════ */

export function adaptSettings(raw: unknown): PersonaSettings {
  const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  return {
    mode: normalizePersonaMode(readField(record, ['mode', 'personaMode'])),
    voiceEnabled: toBool(readField(record, ['voiceEnabled']), true),
    autoRead: toBool(readField(record, ['autoRead']), false),
    autoMoveEnabled: toBool(readField(record, ['autoMoveEnabled']), true),
    speechRate: clampSpeechRate(toNumber(readField(record, ['speechRate']), DEFAULT_SPEECH_RATE)),
    avatarKey: avatarStyleToKey(readField(record, ['avatarStyle', 'avatarKey'])),
  }
}

export function adaptOverview(raw: unknown): PersonaOverview {
  const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  return {
    settings: adaptSettings(record.settings),
    greeting: toText(readField(record, ['greeting'])),
    todayCheckedIn: toBool(readField(record, ['todayCheckedIn']), false),
    currentStreakDays: toNumber(readField(record, ['currentStreakDays']), 0),
    weekCheckinCount: toNumber(readField(record, ['weekCheckinCount']), 0),
    todayTaskCount: toNumber(readField(record, ['todayTaskCount']), 0),
    completedTaskCount: toNumber(readField(record, ['completedTaskCount']), 0),
    overdueTaskCount: toNumber(readField(record, ['overdueTaskCount']), 0),
    estimatedStudyMinutes: toNumber(readField(record, ['estimatedStudyMinutes']), 0),
  }
}

export function adaptCheckinResult(raw: unknown, payload: CheckinPayload): CheckinResult {
  const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  return {
    checkinDate: toText(readField(record, ['checkinDate']), new Date().toISOString().slice(0, 10)),
    checkedIn: toBool(readField(record, ['checkedIn']), true),
    studyMinutes: toNumber(readField(record, ['studyMinutes']), payload.studyMinutes ?? 0),
    mood: normalizeCheckinMood(readField(record, ['mood']), payload.mood),
    currentStreakDays: toNumber(readField(record, ['currentStreakDays']), 0),
    encouragement: toText(readField(record, ['encouragement'])),
  }
}

/** 打卡请求体：camelCase，mood 大写，note 为空就不传 */
export function buildCheckinBody(payload: CheckinPayload): Record<string, unknown> {
  const body: Record<string, unknown> = { mood: payload.mood.toUpperCase() }
  if (payload.studyMinutes !== undefined) body.studyMinutes = payload.studyMinutes
  if (payload.note) body.note = payload.note
  return body
}

/* ══════════════════════════════════════════════════════════════
 * 三、请求函数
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
  if (isPersonaMockEnabled()) {
    if (getPersonaMockScenario() === 'error') throw mockServiceError()
    return mockSaveSettings(payload)
  }

  const body: Record<string, unknown> = {}
  if (payload.mode !== undefined) body.mode = payload.mode.toUpperCase()
  if (payload.voiceEnabled !== undefined) body.voiceEnabled = payload.voiceEnabled
  if (payload.autoRead !== undefined) body.autoRead = payload.autoRead
  if (payload.autoMoveEnabled !== undefined) body.autoMoveEnabled = payload.autoMoveEnabled
  if (payload.speechRate !== undefined) body.speechRate = clampSpeechRate(payload.speechRate)
  if (payload.avatarKey !== undefined) {
    body.avatarStyle = KEY_TO_AVATAR_STYLE[payload.avatarKey] ?? DEFAULT_AVATAR_STYLE
  }

  if (!Object.keys(body).length) return fetchPersonaSettings()
  return adaptSettings(await put<unknown>(PERSONA_PATHS.settings, body))
}

/** 今日打卡：PUT /persona/checkins/today，重复提交即更新，不会返回 409 */
export async function checkinToday(payload: CheckinPayload): Promise<CheckinResult> {
  if (isPersonaMockEnabled()) {
    if (getPersonaMockScenario() === 'error') throw mockServiceError()
    return mockCheckin(payload)
  }
  const result = await put<unknown>(PERSONA_PATHS.checkinToday, buildCheckinBody(payload))
  return adaptCheckinResult(result, payload)
}

/** yyyy-MM-dd，按本地时区算，避免 UTC 跨天把「今天」算成昨天 */
export function toDateKey(date: Date): string {
  const year = date.getFullYear()
  const month = `${date.getMonth() + 1}`.padStart(2, '0')
  const day = `${date.getDate()}`.padStart(2, '0')
  return `${year}-${month}-${day}`
}

export interface CheckinRange {
  /** 起始日（含），缺省为最近 7 天 */
  from?: Date
  /** 结束日（含），缺省为今天 */
  to?: Date
}

/** 打卡日历：GET /persona/checkins?from&to，返回按日期升序的条目 */
export async function fetchCheckins(range: CheckinRange = {}): Promise<CheckinDay[]> {
  if (isPersonaMockEnabled()) {
    if (getPersonaMockScenario() === 'error') throw mockServiceError()
    const today = range.to ?? new Date()
    const days = Math.max(
      1,
      Math.round(((range.to ?? today).getTime() - (range.from ?? today).getTime()) / 86400000) + 1,
    )
    return Array.from({ length: days }, (_, index) => {
      const date = new Date(today)
      date.setDate(today.getDate() - (days - 1 - index))
      const key = toDateKey(date)
      const checked = index < days - 1 ? index % 2 === 0 : mockOverview().todayCheckedIn
      return {
        date: key,
        checkedIn: checked,
        studyMinutes: checked ? 60 + index * 5 : 0,
      }
    })
  }

  const to = range.to ?? new Date()
  const from = range.from ?? new Date(to.getTime() - 6 * 86400000)
  const raw = await get<unknown>(PERSONA_PATHS.checkins, {
    params: { from: toDateKey(from), to: toDateKey(to) },
  })
  const list = Array.isArray(raw) ? raw : []
  return list
    .map((item) => {
      const row = (item ?? {}) as Record<string, unknown>
      return {
        date: toText(readField(row, ['checkinDate'])),
        checkedIn: true,
        studyMinutes: toNumber(readField(row, ['studyMinutes']), 0),
        mood: row.mood ? normalizeCheckinMood(row.mood) : undefined,
      }
    })
    .filter((day) => Boolean(day.date))
    .sort((a, b) => a.date.localeCompare(b.date))
}

/** 最近七天打卡（概览页横幅用），后端异常时不打断页面，退化为空数组 */
export async function fetchRecentCheckins(): Promise<CheckinDay[]> {
  try {
    return await fetchCheckins()
  } catch {
    return []
  }
}
