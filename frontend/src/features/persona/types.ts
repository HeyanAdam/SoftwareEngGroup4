/**
 * AI 伴学数字人（persona）前端类型
 *
 * 契约来源：已合并的 PersonaController（main @ 171cbca）+ 成员 B 前端操作文档。
 *
 * 与后端对齐的三个决定：
 * 1. 后端 mode 存大写 SCHOLAR / GENTLE / STRICT，前端内部统一小写，
 *    大小写只在 api 层 normalizePersonaMode / 保存时 toUpperCase 消化；
 * 2. 后端存 avatarStyle（当前仅 DEFAULT），前端内部按模型目录名 avatarKey 管理资源，
 *    映射在 api 层 AVATAR_STYLE_TO_KEY 与 live2d/modelMap.ts；
 * 3. 语速 0.70~1.30（后端会校验），前端 clamp 后再提交。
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
  /** 语速倍率，0.70 ~ 1.30（后端校验范围） */
  speechRate: number
  /** 形象标识，对应 public/live2d/models 下的目录名；后端存 avatarStyle */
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

/** 桌宠位置 key */
export const PERSONA_PET_POSITION_KEY = 'kaoyan.persona.pet.position.v1'

/** 桌宠隐藏状态 key */
export const PERSONA_PET_HIDDEN_KEY = 'kaoyan.persona.pet.hidden.v1'

/** 开发期 Mock 开关 key */
export const PERSONA_MOCK_KEY = 'kaoyan.persona.mock'