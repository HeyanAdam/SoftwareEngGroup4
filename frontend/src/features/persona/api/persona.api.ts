/**
 * 数字人接口适配层
 *
 * 【精读】所属任务：AI 数字人（前端 API 适配层）。
 * 【精读】文件定位：所有 /persona 请求的唯一出口；normalize* 做大小写/非法值兜底，adapt* 把后端原始 JSON 收窄成前端类型，保证脏数据不进组件。
 * 【精读】核心链路：fetchPersonaOverview → GET /persona/overview（页面唯一总请求）；savePersonaSettings → PUT /persona/settings（空 body 时直接回读，不发请求）；checkinToday → PUT /persona/checkins/today（upsert，无 Idempotency-Key）。
 * 【精读】易混：请求体 mode / mood 发大写、响应回来的都转小写；speechRate 提交前 clampSpeechRate（0.70~1.30），后端越界会 400。
 * 【精读】边界：adaptSettings 的缺省兜底与 PersonaSettingsService.defaultSettings() 对齐（voiceEnabled/autoRead 缺省都为 true），响应缺字段时不会把自动朗读误显示为关闭。
 *
 * 统一走 shared/api/request.ts（自带 /api/v1 前缀与 Token），不新建 axios 实例。
 *
 * 契约以 PersonaController 为准：
 * - GET  /persona/settings       → { mode, voiceEnabled, autoRead, speechRate }
 * - PUT  /persona/settings       → 字段全部可空，空表示沿用原值
 * - GET  /persona/overview       → settings + greeting + 打卡/任务统计
 * - PUT  /persona/checkins/today → { studyMinutes, mood, note }，同一天重复提交是 upsert
 *
 * 保留一层薄的 normalize 只做大小写归一与数值兜底，避免脏数据直接进组件。
 */

import { get, put } from '../../../shared/api/request'
import type {
  CheckinMood,
  CheckinPayload,
  CheckinResult,
  PersonaMode,
  PersonaOverview,
  PersonaSettings,
} from '../types'

export const PERSONA_PATHS = {
  settings: '/persona/settings',
  overview: '/persona/overview',
  /** 打卡写：PUT 语义上是 upsert，天然幂等，不需要 Idempotency-Key */
  checkinToday: '/persona/checkins/today',
} as const

/** 语速合法区间，与 PersonaSettingsService.MIN/MAX_SPEECH_RATE 保持一致 */
export const MIN_SPEECH_RATE = 0.7
export const MAX_SPEECH_RATE = 1.3
/** 后端默认语速 */
export const DEFAULT_SPEECH_RATE = 0.95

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

/* ══════════════════════════════════════════════════════════════
 * 适配器
 * ══════════════════════════════════════════════════════════════ */

export function adaptSettings(raw: unknown): PersonaSettings {
  const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  return {
    mode: normalizePersonaMode(readField(record, ['mode', 'personaMode'])),
    voiceEnabled: toBool(readField(record, ['voiceEnabled']), true),
    autoRead: toBool(readField(record, ['autoRead']), true),
    speechRate: clampSpeechRate(toNumber(readField(record, ['speechRate']), DEFAULT_SPEECH_RATE)),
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

/** 本地日历日期（YYYY-MM-DD）；不能用 toISOString()，UTC 比北京时间晚 8 小时会差一天 */
function localDateString(date: Date = new Date()): string {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

export function adaptCheckinResult(raw: unknown, payload: CheckinPayload): CheckinResult {
  const record = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  return {
    checkinDate: toText(readField(record, ['checkinDate']), localDateString()),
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
 * 请求函数
 * ══════════════════════════════════════════════════════════════ */

export async function fetchPersonaOverview(): Promise<PersonaOverview> {
  return adaptOverview(await get<unknown>(PERSONA_PATHS.overview))
}

export async function fetchPersonaSettings(): Promise<PersonaSettings> {
  return adaptSettings(await get<unknown>(PERSONA_PATHS.settings))
}

export async function savePersonaSettings(
  payload: Partial<PersonaSettings>,
): Promise<PersonaSettings> {
  const body: Record<string, unknown> = {}
  if (payload.mode !== undefined) body.mode = payload.mode.toUpperCase()
  if (payload.voiceEnabled !== undefined) body.voiceEnabled = payload.voiceEnabled
  if (payload.autoRead !== undefined) body.autoRead = payload.autoRead
  if (payload.speechRate !== undefined) body.speechRate = clampSpeechRate(payload.speechRate)

  if (!Object.keys(body).length) return fetchPersonaSettings()
  return adaptSettings(await put<unknown>(PERSONA_PATHS.settings, body))
}

/** 今日打卡：PUT /persona/checkins/today，重复提交即更新，不会返回 409 */
export async function checkinToday(payload: CheckinPayload): Promise<CheckinResult> {
  const result = await put<unknown>(PERSONA_PATHS.checkinToday, buildCheckinBody(payload))
  return adaptCheckinResult(result, payload)
}
