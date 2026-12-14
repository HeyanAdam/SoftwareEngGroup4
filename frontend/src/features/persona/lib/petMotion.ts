/**
 * 桌宠运动算法（纯函数，不依赖 Vue / Pinia / DOM 实例）
 *
 * 拆出来的原因：边界约束、候选点排除、暂停条件这三块最容易出错，
 * 放在组件里只能靠肉眼验收，放在这里可以用 jsdom 直接断言。
 * 组件负责把 Store 和 DOM 测量结果组装成 PetMotionContext。
 */

export interface PetPoint {
  x: number
  y: number
}

/** 与 DOMRect 结构兼容，方便直接传 getBoundingClientRect() 的结果 */
export interface PetRect {
  left: number
  top: number
  right: number
  bottom: number
}

export interface PetMotionContext {
  viewportWidth: number
  viewportHeight: number
  petWidth: number
  petHeight: number
  pageMargin: number
  headerHeight: number
  /** 实际侧栏宽度：MainLayout 是 220px（B 文档写 232 与代码不符，以代码为准） */
  sidebarWidth: number
  current: PetPoint
  avoidRects: PetRect[]
  reducedMotion: boolean
  pageVisible: boolean
  mobile: boolean
  autoMoveEnabled: boolean
  expanded: boolean
  busy: boolean
  /** 用户最近是否有操作（20 秒静默期由调用方换算成布尔值） */
  recentlyActive: boolean
}

/** 桌宠尺寸：桌面 84，手机 56（B 文档 6.1 节） */
export const PET_SIZE_DESKTOP = 84
export const PET_SIZE_MOBILE = 56
export const PET_PAGE_MARGIN = 20
export const PET_HEADER_HEIGHT = 64
export const PET_SIDEBAR_WIDTH = 220
/** 判定「点击」而不是「拖动」的位移阈值 */
export const PET_DRAG_THRESHOLD = 5
/** 候选点与当前点、与交互区之间的最小安全距离 */
export const PET_MIN_GAP = 80
export const PET_AVOID_PADDING = 24
/** 移动距离上限：可用区域的 25% */
export const PET_MAX_TRAVEL_RATIO = 0.25

interface Bounds {
  minX: number
  minY: number
  maxX: number
  maxY: number
  empty: boolean
}

function computeBounds(context: PetMotionContext): Bounds {
  const { pageMargin, headerHeight, sidebarWidth, petWidth, petHeight } = context
  const minX = sidebarWidth + pageMargin
  const minY = headerHeight + pageMargin
  const maxX = context.viewportWidth - petWidth - pageMargin
  const maxY = context.viewportHeight - petHeight - pageMargin
  // 窗口小到放不下时不再允许移动，固定在可显示角落
  return { minX, minY, maxX, maxY, empty: maxX < minX || maxY < minY }
}

export function clampPetPosition(point: PetPoint, context: PetMotionContext): PetPoint {
  const bounds = computeBounds(context)
  if (bounds.empty) {
    return { x: Math.max(0, bounds.minX), y: Math.max(0, bounds.minY) }
  }
  return {
    x: Math.min(bounds.maxX, Math.max(bounds.minX, point.x)),
    y: Math.min(bounds.maxY, Math.max(bounds.minY, point.y)),
  }
}

/** 默认位置：右下角，距右/下 pageMargin */
export function defaultPetPosition(context: PetMotionContext): PetPoint {
  return clampPetPosition(
    {
      x: context.viewportWidth - context.petWidth - context.pageMargin,
      y: context.viewportHeight - context.petHeight - context.pageMargin,
    },
    context,
  )
}

function inflate(rect: PetRect, padding: number): PetRect {
  return {
    left: rect.left - padding,
    top: rect.top - padding,
    right: rect.right + padding,
    bottom: rect.bottom + padding,
  }
}

function intersects(a: PetRect, b: PetRect): boolean {
  return !(a.right <= b.left || a.left >= b.right || a.bottom <= b.top || a.top >= b.bottom)
}

function rectOf(point: PetPoint, context: PetMotionContext): PetRect {
  return {
    left: point.x,
    top: point.y,
    right: point.x + context.petWidth,
    bottom: point.y + context.petHeight,
  }
}

/** 单点是否落在某个安全格子里（会排除被交互区/当前点挡住的候选） */
function isCandidateSafe(point: PetPoint, context: PetMotionContext): boolean {
  const clamped = clampPetPosition(point, context)
  // 被夹回说明原点会露出视口，直接淘汰
  if (Math.abs(clamped.x - point.x) > 0.5 || Math.abs(clamped.y - point.y) > 0.5) return false

  const box = rectOf(point, context)
  for (const rect of context.avoidRects) {
    if (intersects(box, inflate(rect, PET_AVOID_PADDING))) return false
  }
  const dx = point.x - context.current.x
  const dy = point.y - context.current.y
  if (Math.hypot(dx, dy) < PET_MIN_GAP) return false
  return true
}

/**
 * 生成安全候选点：优先右边缘、下边缘、右下角，最多 8 个。
 * 不做全页面随机，否则桌宠会突然横穿正文。
 */
export function buildSafeCandidates(context: PetMotionContext): PetPoint[] {
  const bounds = computeBounds(context)
  if (bounds.empty) return []
  const { minX, minY, maxX, maxY } = bounds
  const midX = (minX + maxX) / 2
  const midY = (minY + maxY) / 2
  const raw: PetPoint[] = [
    { x: maxX, y: maxY },
    { x: maxX, y: midY },
    { x: maxX, y: minY },
    { x: midX, y: maxY },
    { x: minX, y: maxY },
    { x: midX, y: midY },
    { x: minX, y: midY },
    { x: midX, y: minY },
  ]
  const seen: PetPoint[] = []
  for (const point of raw) {
    if (!isCandidateSafe(point, context)) continue
    if (seen.some((item) => Math.hypot(item.x - point.x, item.y - point.y) < 1)) continue
    seen.push(point)
    if (seen.length >= 8) break
  }
  return seen
}

/** B 文档 16.3 的十条前置条件，任一不满足就停在原地，不排队 */
export function canAutoMove(context: PetMotionContext): boolean {
  if (!context.autoMoveEnabled) return false
  if (context.mobile || context.viewportWidth <= 768) return false
  if (context.reducedMotion) return false
  if (!context.pageVisible) return false
  if (context.expanded) return false
  if (context.busy) return false
  if (context.recentlyActive) return false
  return true
}

export function chooseAutoTarget(context: PetMotionContext): PetPoint | null {
  if (!canAutoMove(context)) return null
  const candidates = buildSafeCandidates(context)
  if (!candidates.length) return null

  // 单次移动不超过可用区域的 25%
  const bounds = computeBounds(context)
  const maxTravel = Math.hypot(bounds.maxX - bounds.minX, bounds.maxY - bounds.minY)
    * PET_MAX_TRAVEL_RATIO
  const reachable = candidates.filter(
    (point) => Math.hypot(point.x - context.current.x, point.y - context.current.y) <= maxTravel,
  )
  const pool = reachable.length ? reachable : candidates
  return pool[Math.floor(Math.random() * pool.length)] ?? null
}

/** 恢复历史位置：窗口尺寸变了要重新夹回安全区（B 文档 16.2 位置恢复） */
export function restorePetPosition(
  saved: { x: number; y: number; viewportWidth: number; viewportHeight: number } | null,
  context: PetMotionContext,
): PetPoint {
  if (!saved || !Number.isFinite(saved.x) || !Number.isFinite(saved.y)) {
    return defaultPetPosition(context)
  }
  return clampPetPosition({ x: saved.x, y: saved.y }, context)
}

/**
 * 读取浏览器计算后的 translate 位移。自动巡游中途被打断时，用它把逻辑坐标
 * 冻结在“当前真正画出来的位置”，而不是跳到已经写入的动画目标点。
 */
export function parseTranslateTransform(transform: string | null | undefined): PetPoint | null {
  if (!transform || transform === 'none') return null
  const matrix3d = transform.match(/^matrix3d\((.+)\)$/i)
  if (matrix3d) {
    const values = matrix3d[1].split(',').map((item) => Number(item.trim()))
    if (values.length >= 16 && Number.isFinite(values[12]) && Number.isFinite(values[13])) {
      return { x: values[12], y: values[13] }
    }
    return null
  }
  const matrix = transform.match(/^matrix\((.+)\)$/i)
  if (matrix) {
    const values = matrix[1].split(',').map((item) => Number(item.trim()))
    if (values.length >= 6 && Number.isFinite(values[4]) && Number.isFinite(values[5])) {
      return { x: values[4], y: values[5] }
    }
    return null
  }
  const translate3d = transform.match(/^translate3d\(([^,]+),([^,]+),/i)
  if (translate3d) {
    const x = Number.parseFloat(translate3d[1])
    const y = Number.parseFloat(translate3d[2])
    if (Number.isFinite(x) && Number.isFinite(y)) return { x, y }
  }
  return null
}
