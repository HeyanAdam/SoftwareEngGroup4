/**
 * AI 伴学数字人（persona）前端类型
 *
 * 契约来源：
 * - 《AI数字人_成员B_前端数字人与语音交互操作文档》第 4.2 节（冻结类型）
 * - 《数字人_00_数据表设计与建表规范》4.1 / 4.2（persona_setting / persona_checkin）
 *
 * 与后端对齐的两个决定：
 * 1. persona_mode 在库里存小写 `scholar / gentle / strict`，前端同样用小写，
 *    大小写差异只在 api 层 normalizePersonaMode 里消化，不散落进组件；
 * 2. 后端只有 `avatar_key`，没有 avatarStyle，前端直接叫 avatarKey，
 *    由 live2d/modelMap.ts 映射到 model3.json 路径。
 */

/** 数字人模式（与 persona_setting.persona_mode 一致，小写） */
export type PersonaMode = 'scholar' | 'gentle' | 'strict'

/** 打卡情绪（对应 B 文档的 GREAT / GOOD / NORMAL / LOW） */
export type CheckinMood = 'great' | 'good' | 'normal' | 'low'

/** 数字人状态：驱动 Live2D 动作与气泡文案 */
export type PersonaSpeechState = 'idle' | 'listening' | 'thinking' | 'speaking'

/** 桌宠运动状态机 */
export type PersonaPetMotionState = 'idle' | 'moving' | 'dragging' | 'paused'

export interface PersonaSettings {
  mode: PersonaMode
  voiceEnabled: boolean
  autoRead: boolean
  autoMoveEnabled: boolean
  /** 语速倍率，0.5 ~ 2 */
  speechRate: number
  /** 形象标识，对应 public/live2d/models 下的目录名 */
  avatarKey: string
}

export interface PersonaOverview {
  settings: PersonaSettings
  greeting: string
  todayCheckedIn: boolean
  currentStreakDays: number
  weekCheckinCount: number
  todayTaskCount: number
  completedTaskCount: number
  overdueTaskCount: number
  estimatedStudyMinutes: number
}

export interface CheckinPayload {
  studyMinutes?: number
  mood: CheckinMood
  note?: string
}

export interface CheckinResult {
  checkinDate: string
  checkedIn: boolean
  studyMinutes: number
  mood: CheckinMood
  currentStreakDays: number
  encouragement: string
}

/** 最近七天打卡条带的一格 */
export interface CheckinDay {
  /** yyyy-MM-dd */
  date: string
  checkedIn: boolean
  studyMinutes: number
  mood?: CheckinMood
}

/**
 * 后端未落库的三个字段（auto_read / auto_move_enabled / speech_rate 在 V27 里没有列）。
 * 在成员 A 补列之前，这三个值本地兜底，避免「关掉自动巡游后刷新又开了」。
 */
export const PERSONA_LOCAL_FIELDS = ['autoRead', 'autoMoveEnabled', 'speechRate'] as const

export type PersonaLocalField = (typeof PERSONA_LOCAL_FIELDS)[number]

/** 本地兜底存储 key（只存偏好，不存聊天/录音等敏感数据） */
export const PERSONA_LOCAL_SETTINGS_KEY = 'kaoyan.persona.settings.local.v1'

/** 桌宠位置 key */
export const PERSONA_PET_POSITION_KEY = 'kaoyan.persona.pet.position.v1'

/** 桌宠隐藏状态 key */
export const PERSONA_PET_HIDDEN_KEY = 'kaoyan.persona.pet.hidden.v1'

/** 开发期 Mock 开关 key */
export const PERSONA_MOCK_KEY = 'kaoyan.persona.mock'