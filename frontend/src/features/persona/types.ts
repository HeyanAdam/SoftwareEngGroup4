/**
 * AI 伴学数字人（persona）前端类型
 *
 * 与后端 PersonaController 对齐：
 * 1. 后端 mode 存大写 SCHOLAR / GENTLE / STRICT，前端内部统一小写，
 *    大小写只在 api 层 normalizePersonaMode / 保存时 toUpperCase 消化；
 * 2. 后端仍返回 autoMoveEnabled、avatarStyle 等字段，简化后的前端不再使用，
 *    适配层直接忽略，不改动后端 DTO 与迁移；
 * 3. 语速 0.70~1.30（后端会校验），前端 clamp 后再提交。
 */

/** 数字人模式（与 persona_setting.persona_mode 一致，小写） */
export type PersonaMode = 'scholar' | 'gentle' | 'strict'

/** 打卡情绪（对应 GREAT / GOOD / NORMAL / LOW） */
export type CheckinMood = 'great' | 'good' | 'normal' | 'low'

/** 数字人状态：驱动形象动画与气泡文案 */
export type PersonaSpeechState = 'idle' | 'thinking' | 'speaking'

export interface PersonaSettings {
  mode: PersonaMode
  voiceEnabled: boolean
  autoRead: boolean
  /** 语速倍率，0.70 ~ 1.30（后端校验范围） */
  speechRate: number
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

/** 桌宠位置 key（固定角落 + 可拖拽，位置存本地） */
export const PERSONA_PET_POSITION_KEY = 'kaoyan.persona.pet.position.v1'

/** 桌宠隐藏状态 key */
export const PERSONA_PET_HIDDEN_KEY = 'kaoyan.persona.pet.hidden.v1'
