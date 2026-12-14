import { describe, expect, it } from 'vitest'
import {
  ACTION_GROUP_CANDIDATES,
  resolveModeVisual,
  resolveMotionPlan,
} from '../live2d/motionMap'

describe('数字人三种真实模式参数', () => {
  it('三套模式拥有不同的速度、眉眼和身体姿态', () => {
    const scholar = resolveModeVisual('scholar')
    const gentle = resolveModeVisual('gentle')
    const strict = resolveModeVisual('strict')

    expect(scholar.speed).toBeGreaterThan(strict.speed)
    expect(strict.speed).toBeGreaterThan(gentle.speed)
    expect(strict.browY).toBeLessThan(scholar.browY)
    expect(scholar.browY).toBeLessThan(gentle.browY)
    expect(gentle.eyeSmile).toBeGreaterThan(scholar.eyeSmile)
    expect(gentle.headAngleZ).toBeGreaterThan(3)
    expect(gentle.bodyAngleZ).toBeGreaterThan(1)
    expect(strict.headAngleY).toBeGreaterThan(scholar.headAngleY)
    expect(gentle.swayAmplitude).toBeGreaterThan(strict.swayAmplitude)
  })

  it('说话和倾听使用 Haru 真实存在的 Use 动作组', () => {
    expect(ACTION_GROUP_CANDIDATES[0]).toBe('Use')
    const listening = resolveMotionPlan('gentle', 'listening')
    const speaking = resolveMotionPlan('gentle', 'speaking')
    expect(listening.actionGroup).toBe('Use')
    expect(speaking.actionGroup).toBe('Use')
    expect(speaking.mouth).toBe(true)
    expect(speaking.speed).toBe(resolveModeVisual('gentle').speed)
  })
})
