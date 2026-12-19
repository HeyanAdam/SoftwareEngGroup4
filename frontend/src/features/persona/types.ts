/**
 * AI 伴学数字人（persona）前端类型
 *
 * 【精读】所属任务：AI 数字人（前端类型定义）。
 * 【精读】文件定位：只放类型与两个 localStorage 键，不含逻辑；PersonaMode 是前端小写联合类型，后端存大写 SCHOLAR/GENTLE/STRICT。
 * 【精读】链路：PersonaSettings ← adaptSettings；PersonaOverview ← GET /persona/overview；CheckinPayload → buildCheckinBody → PUT /persona/checkins/today。
 * 【精读】边界：字段与后端 PersonaSettingsVO 严格一一对应（mode/voiceEnabled/autoRead/speechRate），后端已删除旧巡游/形象字段，前端也不再忽略任何多余字段。
 * 【精读】易混：PERSONA_PET_POSITION_KEY 与 PERSONA_PET_HIDDEN_KEY 只在桌宠坐标/隐藏用，不进 Pinia，也不同步服务端。
 *
 * 与后端 PersonaController 对齐：
 * 1. 后端 mode 存大写 SCHOLAR / GENTLE / STRICT，前端内部统一小写，
 *    大小写只在 api 层 normalizePersonaMode / 保存时 toUpperCase 消化；
 * 2. 语速 0.70~1.30（后端会校验），前端 clamp 后再提交。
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
