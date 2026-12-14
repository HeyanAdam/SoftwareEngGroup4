/**
 * 数字人文案与视觉配置（单一来源）
 * 组件只引用这里，改文案不改逻辑；三种模式的差异也集中在这张表里。
 */

import type { CheckinMood, PersonaMode, PersonaSpeechState } from '../types'

export interface PersonaModeMeta {
  mode: PersonaMode
  name: string
  /** 模式卡上的能力描述，三行以内 */
  description: string
  /** 主色，直接写 CSS 变量值 */
  color: string
  /** Live2D 表情名（模型没有该表情时由 motionMap 静默跳过） */
  expression: string
  /** 待机动作组名 */
  idleMotion: string
  /** 待机动作播放速度倍率：学霸节奏快、温柔更舒缓 */
  motionSpeed: number
  /** 没有后端问候时的兜底文案 */
  fallbackGreeting: string
}

export const PERSONA_MODES: readonly PersonaModeMeta[] = [
  {
    mode: 'scholar',
    name: '学霸模式',
    description: '高密度任务 / 强化练习 / 原理追问',
    color: '#3f9c5a',
    expression: 'scholar',
    idleMotion: 'Idle',
    motionSpeed: 1.4,
    fallbackGreeting: '今天先把最难的原理啃下来：先做题，再回头看定义。',
  },
  {
    mode: 'gentle',
    name: '温柔模式',
    description: '情绪安抚 / 小步推进 / 鼓励式反馈',
    color: '#e6a23c',
    expression: 'gentle',
    idleMotion: 'Idle',
    motionSpeed: 0.8,
    fallbackGreeting: '慢慢来，今天只要完成最小的一步，也算往前走。',
  },
  {
    mode: 'strict',
    name: '严管模式',
    description: '明确截止 / 逾期优先 / 执行复盘',
    color: '#e05a4f',
    expression: 'strict',
    idleMotion: 'Idle',
    motionSpeed: 1,
    fallbackGreeting: '逾期任务优先，今天先清掉最晚的那一个。',
  },
]

export function getModeMeta(mode: PersonaMode): PersonaModeMeta {
  return PERSONA_MODES.find((item) => item.mode === mode) ?? PERSONA_MODES[1]
}

/** 状态的中文标签：动画不能是唯一表达，旁边必须有字 */
export const SPEECH_STATE_LABEL: Record<PersonaSpeechState, string> = {
  idle: '待机',
  listening: '正在听…',
  thinking: '思考中…',
  speaking: '正在说…',
}

export const MOOD_OPTIONS: readonly { value: CheckinMood; label: string }[] = [
  { value: 'great', label: '很好' },
  { value: 'good', label: '不错' },
  { value: 'normal', label: '一般' },
  { value: 'low', label: '低落' },
]

export function getMoodLabel(mood: CheckinMood): string {
  return MOOD_OPTIONS.find((item) => item.value === mood)?.label ?? '不错'
}

/** 低落时不用红色警告，先给最小目标 */
export const LOW_MOOD_TIP = '今天先完成最小任务也算进步'
export const LOW_MOOD_CHAT_PROMPT = '我今天状态不太好，想先聊聊，再一起定一个最小目标。'

/** 严重心理危机不前端判断，只给固定出口 */
export const CRISIS_TIP = '如果情绪已经影响到生活，请联系你信任的人或学校心理中心。'

export const QUICK_PROMPTS: readonly string[] = [
  '今天应该先学什么？',
  '我有点焦虑，陪我梳理一下',
  '检查我的任务进度',
  '帮我制定今晚的最小目标',
]

/** 打卡弹窗的默认备注上限 */
export const CHECKIN_NOTE_LIMIT = 200