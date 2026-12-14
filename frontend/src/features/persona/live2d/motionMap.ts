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
  browLeftY: 'ParamBrowLY',
  browRightY: 'ParamBrowRY',
  eyeLeftSmile: 'ParamEyeLSmile',
  eyeRightSmile: 'ParamEyeRSmile',
  eyeBallX: 'ParamEyeBallX',
  eyeBallY: 'ParamEyeBallY',
  angleX: 'ParamAngleX',
  angleY: 'ParamAngleY',
  angleZ: 'ParamAngleZ',
  bodyAngleZ: 'ParamBodyAngleZ',
  breath: 'ParamBreath',
} as const

export interface ModeVisualProfile {
  /** 参数型待机动作的速度倍率。Haru 只有 Idle/Use 两组动作，没有可切换的表情文件。 */
  speed: number
  browY: number
  eyeSmile: number
  mouthForm: number
  headAngleY: number
  headAngleZ: number
  bodyAngleZ: number
  nodAmplitude: number
  swayAmplitude: number
  breathHz: number
}

const MODE_VISUALS: Record<PersonaMode, ModeVisualProfile> = {
  scholar: {
    speed: 1.35,
    browY: -0.14,
    eyeSmile: 0.05,
    mouthForm: 0.05,
    headAngleY: 0.8,
    headAngleZ: 0,
    bodyAngleZ: -0.6,
    nodAmplitude: 1.4,
    swayAmplitude: 0.5,
    breathHz: 0.3,
  },
  gentle: {
    speed: 0.78,
    browY: 0.08,
    eyeSmile: 0.8,
    mouthForm: 0.55,
    headAngleY: -0.8,
    headAngleZ: 7,
    bodyAngleZ: 3.5,
    nodAmplitude: 0.7,
    swayAmplitude: 2,
    breathHz: 0.22,
  },
  strict: {
    speed: 1.12,
    browY: -0.28,
    eyeSmile: 0,
    mouthForm: -0.15,
    headAngleY: 1.5,
    headAngleZ: 0,
    bodyAngleZ: 0.4,
    nodAmplitude: 1.1,
    swayAmplitude: 0.35,
    breathHz: 0.34,
  },
}

export function resolveModeVisual(mode: PersonaMode): ModeVisualProfile {
  return MODE_VISUALS[mode] ?? MODE_VISUALS.gentle
}

export interface MotionPlan {
  /** 待机动作组名，null 表示让模型自己保持当前动作 */
  idleGroup: string | null
  /** 一次性动作组名（说话、倾听时用） */
  actionGroup: string | null
  /** 播放优先级：0 None / 1 Idle / 2 Normal / 3 Force */
  priority: number
  /** 是否开启口型驱动 */
  mouth: boolean
  /** 待机动作速度倍率 */
  speed: number
  /** 视线/头部偏移（thinking 时目光上移） */
  eyeBallY: number
  angleY: number
  visual: ModeVisualProfile
}

export function resolveMotionPlan(mode: PersonaMode, state: PersonaSpeechState): MotionPlan {
  const meta = getModeMeta(mode)
  const visual = resolveModeVisual(mode)
  const base: MotionPlan = {
    idleGroup: meta.idleMotion,
    actionGroup: null,
    priority: 1,
    mouth: false,
    speed: visual.speed,
    eyeBallY: 0,
    angleY: 0,
    visual,
  }

  switch (state) {
    case 'listening':
      return { ...base, actionGroup: 'Use', priority: 2, eyeBallY: 0.2 }
    case 'thinking':
      return { ...base, actionGroup: null, priority: 1, eyeBallY: 0.7, angleY: 0.4 }
    case 'speaking':
      return { ...base, actionGroup: 'Use', priority: 2, mouth: true }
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

/** 动作名候选：不同来源的模型差异很大，按可能性从高到低排 */
export const IDLE_GROUP_CANDIDATES = ['Idle', 'idle', 'Idle_00', 'Daiji'] as const
/** Use 是 Cubism 官方样例（Haru 等）里「互动动作」的组名，没有 TapBody 的模型靠它 */
export const ACTION_GROUP_CANDIDATES = ['Use', 'TapBody', 'Flick', 'Tap', 'Idle'] as const
