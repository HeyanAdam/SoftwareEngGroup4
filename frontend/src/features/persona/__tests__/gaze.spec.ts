import { describe, expect, it } from 'vitest'
import { gazeFromPointer, smoothGaze } from '../live2d/gaze'

const bounds = { left: 100, top: 100, width: 240, height: 240 }

describe('Live2D 眼神跟随', () => {
  it('鼠标在正中央时视线居中', () => {
    const gaze = gazeFromPointer(220, 205.6, bounds)
    expect(gaze.x).toBeCloseTo(0, 5)
    expect(gaze.y).toBeCloseTo(0, 5)
  })

  it('鼠标在右侧和上方时产生对应方向且限制在合法范围', () => {
    const rightUp = gazeFromPointer(1000, -500, bounds)
    expect(rightUp.x).toBe(1)
    expect(rightUp.y).toBe(-0.9)
    const leftDown = gazeFromPointer(-500, 1000, bounds)
    expect(leftDown.x).toBe(-1)
    expect(leftDown.y).toBe(0.9)
  })

  it('无效画布尺寸返回居中', () => {
    expect(gazeFromPointer(10, 10, { left: 0, top: 0, width: 0, height: 0 })).toEqual({ x: 0, y: 0 })
  })

  it('平滑函数向目标靠近但不会一步跳满', () => {
    const next = smoothGaze({ x: 0, y: 0 }, { x: 1, y: 0.5 }, 16, 110)
    expect(next.x).toBeGreaterThan(0)
    expect(next.x).toBeLessThan(0.2)
    expect(next.y).toBeCloseTo(next.x / 2, 5)
  })
})
