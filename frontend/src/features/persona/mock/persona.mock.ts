/**
 * persona Mock 数据（并行开发用）
 *
 * 规则：
 * 1. 只用于接口未完成时的开发与状态演示，生产构建不自动启用；
 * 2. 覆盖 B 文档第 17 节要求的场景：三模式问候、未打卡/已打卡、
 *    巡游开关两态、今日 3 任务（1 完成 1 逾期）、接口错误、空任务；
 * 3. 内存态，刷新即重置（真实持久化以成员 A 接口为准）。
 */

import { PERSONA_MOCK_KEY } from '../types'
import type {
  CheckinMood,
  CheckinPayload,
  CheckinResult,
  PersonaMode,
  PersonaOverview,
  PersonaSettings,
} from '../types'

type MockScenario = 'default' | 'error' | 'empty' | 'checked'

/** 开发环境 + 手工开关；生产构建一律走真实后端 */
export function isPersonaMockEnabled(): boolean {
  if (typeof localStorage === 'undefined') return false
  return import.meta.env.DEV && localStorage.getItem(PERSONA_MOCK_KEY) === 'on'
}

export function getPersonaMockScenario(): MockScenario {
  const value = localStorage.getItem(`${PERSONA_MOCK_KEY}.scenario`)
  if (value === 'error' || value === 'empty' || value === 'checked') return value
  return 'default'
}

const MODE_GREETING: Record<PersonaMode, string> = {
  scholar: '今天先把最难的原理啃下来：先做题，再回头看定义。',
  gentle: '慢慢来，今天只要完成最小的一步，也算往前走。',
  strict: '逾期任务优先，今天先清掉最晚的那一个。',
}

const MOOD_ENCOURAGEMENT: Record<CheckinMood, string> = {
  great: '状态在线，保持这个节奏。',
  good: '不错的一天，明天继续。',
  normal: '平稳推进也算进度，明天再多一点。',
  low: '今天先完成最小任务也算进步。',
}

let settings: PersonaSettings = {
  mode: 'gentle',
  voiceEnabled: true,
  autoRead: false,
  autoMoveEnabled: true,
  speechRate: 0.95,
  avatarKey: 'student_hiyori',
}

let checkedIn = false
let streakDays = 4
let lastStudyMinutes = 0

function overviewOf(): PersonaOverview {
  const scenario = getPersonaMockScenario()
  const empty = scenario === 'empty'
  const done = checkedIn || scenario === 'checked'
  return {
    settings: { ...settings },
    greeting: MODE_GREETING[settings.mode],
    todayCheckedIn: done,
    currentStreakDays: streakDays,
    weekCheckinCount: 3,
    todayTaskCount: empty ? 0 : 3,
    completedTaskCount: empty ? 0 : 1,
    overdueTaskCount: empty ? 0 : 1,
    estimatedStudyMinutes: empty ? 0 : 135,
  }
}

export function mockOverview(): PersonaOverview {
  return overviewOf()
}

export function mockSettings(): PersonaSettings {
  return { ...settings }
}

export function mockSaveSettings(patch: Partial<PersonaSettings>): PersonaSettings {
  settings = { ...settings, ...patch }
  return { ...settings }
}

export function mockCheckin(payload: CheckinPayload): CheckinResult {
  const studyMinutes = payload.studyMinutes ?? 0
  // PUT 是 upsert：同一天再提交只更新分钟数与情绪，不加连续天数
  const firstTime = !checkedIn
  checkedIn = true
  if (firstTime) streakDays += 1
  lastStudyMinutes = studyMinutes
  return {
    checkinDate: new Date().toISOString().slice(0, 10),
    checkedIn: true,
    studyMinutes: lastStudyMinutes,
    mood: payload.mood,
    currentStreakDays: streakDays,
    encouragement: MOOD_ENCOURAGEMENT[payload.mood],
  }
}

export function isMockCheckedIn(): boolean {
  return checkedIn
}

/** 测试用：重置内存态，避免用例之间互相污染 */
export function resetPersonaMock(): void {
  settings = {
    mode: 'gentle',
    voiceEnabled: true,
    autoRead: false,
    autoMoveEnabled: true,
    speechRate: 0.95,
    avatarKey: 'student_hiyori',
  }
  checkedIn = false
  streakDays = 4
  lastStudyMinutes = 0
}
