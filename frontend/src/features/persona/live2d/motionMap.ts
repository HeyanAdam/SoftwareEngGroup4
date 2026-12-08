/**
 * 模式 × 状态 → Live2D 动作 / 表情 / 参数
 *
 * 官方模型的动作组名并不统一（Idle、TapBody、Idle_00 …），
 * 所以这里只「建议」，真正播放前要用 pickMotionGroup 跟模型实际动作表对一遍，
 * 对不上就静默跳过 —— 一个 404 的动作不能把整个数字人打崩。
 */

import { getModeMeta } from '../lib/persona.copy'
import type { PersonaMode, PersonaSpeechState } from '../types'

/** 用到的 Cubism 参数 ID（标准参数名，绝大多数模型都有） */
export const LIVE2D_PARAMS = {
  mouthOpen: 'ParamMouthOpenY',
  mouthForm: 'ParamMouthForm',
  eyeBallY: 'ParamEyeBallY',
  angleY: 'ParamAngleY',
  angleZ: 'ParamAngleZ',
  breath: 'ParamBreath',
} as const

export interface MotionPlan {
  /** 待机动作组名，null 表示让模型自己保持当前动作 */
  idleGroup: string | null
  /** 一次性动作组名（说话、倾听时用） */
  actionGroup: string | null
  expression: string | null
  /** 播放优先级：0 None / 1 Idle / 2 Normal / 3 Force */
  priority: number
  /** 是否开启口型驱动 */
  mouth: boolean
  /** 待机动作速度倍率 */
  speed: number
  /** 视线/头部偏移（thinking 时目光上移） */
  eyeBallY: number
  angleY: number
}

export function resolveMotionPlan(mode: PersonaMode, state: PersonaSpeechState): MotionPlan {
  const meta = getModeMeta(mode)
  const base: MotionPlan = {
    idleGroup: meta.idleMotion,
    actionGroup: null,
    expression: meta.expression,
    priority: 1,
    mouth: false,
    speed: meta.motionSpeed,
    eyeBallY: 0,
    angleY: 0,
  }

  switch (state) {
    case 'listening':
      return { ...base, actionGroup: 'TapBody', expression: 'listening', priority: 2, eyeBallY: 0.2 }
    case 'thinking':
      return { ...base, actionGroup: null, priority: 1, eyeBallY: 0.7, angleY: 0.4 }
    case 'speaking':
      return { ...base, actionGroup: 'TapBody', priority: 2, mouth: true }
    default:
      return base
  }
}

/** 从模型实际动作组里挑第一个存在的候选，全都没有就返回 null */
export function pickMotionGroup(
  availableGroups: readonly string[],
  candidates: readonly (string | null)[],
): string | null {
  const normalized = availableGroups.map((group) => group.toLowerCase())
  for (const candidate of candidates) {
    if (!candidate) continue
    const index = normalized.indexOf(candidate.toLowerCase())
    if (index >= 0) return availableGroups[index]
  }
  return null
}

/** 表情同理：模型没这个表情时不设，避免 setExpression 抛错 */
export function pickExpression(
  availableExpressions: readonly string[],
  preferred: string | null,
): string | null {
  if (!preferred) return null
  const normalized = availableExpressions.map((name) => name.toLowerCase())
  const index = normalized.indexOf(preferred.toLowerCase())
  return index >= 0 ? availableExpressions[index] : null
}

/** 动作名候选：不同来源的模型差异很大，按可能性从高到低排 */
export const IDLE_GROUP_CANDIDATES = ['Idle', 'idle', 'Idle_00', 'Daiji'] as const
/** Use 是 Cubism 官方样例（Haru 等）里「互动动作」的组名，没有 TapBody 的模型靠它 */
export const ACTION_GROUP_CANDIDATES = ['TapBody', 'Use', 'Flick', 'Tap', 'Idle'] as const