// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import {
  canAutoMove,
  chooseAutoTarget,
  clampPetPosition,
  buildSafeCandidates,
  defaultPetPosition,
  PET_HEADER_HEIGHT,
  PET_PAGE_MARGIN,
  PET_SIDEBAR_WIDTH,
  PET_SIZE_DESKTOP,
  parseTranslateTransform,
  restorePetPosition,
  type PetMotionContext,
} from '../lib/petMotion'

function context(patch: Partial<PetMotionContext> = {}): PetMotionContext {
  return {
    viewportWidth: 1440,
    viewportHeight: 900,
    petWidth: PET_SIZE_DESKTOP,
    petHeight: PET_SIZE_DESKTOP,
    pageMargin: PET_PAGE_MARGIN,
    headerHeight: PET_HEADER_HEIGHT,
    sidebarWidth: PET_SIDEBAR_WIDTH,
    current: { x: 1200, y: 700 },
    avoidRects: [],
    reducedMotion: false,
    pageVisible: true,
    mobile: false,
    autoMoveEnabled: true,
    expanded: false,
    busy: false,
    recentlyActive: false,
    ...patch,
  }
}

describe('petMotion 边界约束', () => {
  it('把越界坐标夹回安全区', () => {
    const result = clampPetPosition({ x: -500, y: 99999 }, context())
    expect(result.x).toBe(PET_SIDEBAR_WIDTH + PET_PAGE_MARGIN)
    expect(result.y).toBe(900 - PET_SIZE_DESKTOP - PET_PAGE_MARGIN)
  })

  it('窗口小于桌宠尺寸时固定在可显示角落，不出现负坐标', () => {
    const result = clampPetPosition({ x: 300, y: 300 }, context({ viewportWidth: 200, viewportHeight: 120 }))
    expect(result.x).toBeGreaterThanOrEqual(0)
    expect(result.y).toBeGreaterThanOrEqual(0)
  })

  it('默认位置贴右下角', () => {
    const point = defaultPetPosition(context())
    expect(point.x).toBe(1440 - PET_SIZE_DESKTOP - PET_PAGE_MARGIN)
    expect(point.y).toBe(900 - PET_SIZE_DESKTOP - PET_PAGE_MARGIN)
  })

  it('恢复历史位置时按新视口重新夹回（窗口变小）', () => {
    const point = restorePetPosition(
      { x: 1300, y: 800, viewportWidth: 1440, viewportHeight: 900 },
      context({ viewportWidth: 1024, viewportHeight: 700 }),
    )
    expect(point.x).toBe(1024 - PET_SIZE_DESKTOP - PET_PAGE_MARGIN)
    expect(point.y).toBe(700 - PET_SIZE_DESKTOP - PET_PAGE_MARGIN)
  })
})

describe('自动巡游中断位置读取', () => {
  it('读取 2D matrix 的当前位移', () => {
    expect(parseTranslateTransform('matrix(1, 0, 0, 1, 640.5, 320.25)')).toEqual({
      x: 640.5,
      y: 320.25,
    })
  })

  it('读取 3D matrix 的当前位移', () => {
    const values = [
      1, 0, 0, 0,
      0, 1, 0, 0,
      0, 0, 1, 0,
      720, 410, 0, 1,
    ]
    expect(parseTranslateTransform(`matrix3d(${values.join(', ')})`)).toEqual({ x: 720, y: 410 })
  })

  it('none 或非法 transform 返回 null', () => {
    expect(parseTranslateTransform('none')).toBeNull()
    expect(parseTranslateTransform('scale(1)')).toBeNull()
  })
})

describe('petMotion 自动巡游前置条件', () => {
  it('默认允许', () => {
    expect(canAutoMove(context())).toBe(true)
  })

  it.each([
    ['关闭开关', { autoMoveEnabled: false }],
    ['移动端', { mobile: true }],
    ['窄屏', { viewportWidth: 700 }],
    ['减弱动画', { reducedMotion: true }],
    ['页面不可见', { pageVisible: false }],
    ['面板展开', { expanded: true }],
    ['AI 正在说话', { busy: true }],
    ['用户刚操作过', { recentlyActive: true }],
  ])('%s 时不允许自动巡游', (_label, patch) => {
    expect(canAutoMove(context(patch as Partial<PetMotionContext>))).toBe(false)
  })

  it('不允许时 chooseAutoTarget 返回 null', () => {
    expect(chooseAutoTarget(context({ autoMoveEnabled: false }))).toBeNull()
  })
})

describe('petMotion 候选点', () => {
  it('候选点都在安全区内', () => {
    const candidates = buildSafeCandidates(context())
    expect(candidates.length).toBeGreaterThan(0)
    for (const point of candidates) {
      expect(point.x).toBeGreaterThanOrEqual(PET_SIDEBAR_WIDTH + PET_PAGE_MARGIN)
      expect(point.x + PET_SIZE_DESKTOP).toBeLessThanOrEqual(1440 - PET_PAGE_MARGIN + 0.5)
      expect(point.y).toBeGreaterThanOrEqual(PET_HEADER_HEIGHT + PET_PAGE_MARGIN)
    }
  })

  it('与输入框等交互区相交的候选点被排除', () => {
    // 右下角整块被聊天输入框占住
    const candidates = buildSafeCandidates(
      context({
        avoidRects: [{ left: 900, top: 600, right: 1440, bottom: 900 }],
      }),
    )
    for (const point of candidates) {
      const overlaps = !(
        point.x + PET_SIZE_DESKTOP <= 900
        || point.x >= 1440
        || point.y + PET_SIZE_DESKTOP <= 600
        || point.y >= 900
      )
      expect(overlaps).toBe(false)
    }
  })

  it('候选点与当前点距离过近时被排除', () => {
    const candidates = buildSafeCandidates(context({ current: { x: 1320, y: 790 } }))
    for (const point of candidates) {
      const distance = Math.hypot(point.x - 1320, point.y - 790)
      expect(distance).toBeGreaterThanOrEqual(80)
    }
  })
})
