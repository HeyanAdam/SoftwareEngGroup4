export interface GazePoint {
  x: number
  y: number
}

export interface GazeBounds {
  left: number
  top: number
  width: number
  height: number
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}

/** 将鼠标在页面中的位置归一化为 Live2D 眼球参数：-1 到 1。 */
export function gazeFromPointer(clientX: number, clientY: number, bounds: GazeBounds): GazePoint {
  if (bounds.width <= 0 || bounds.height <= 0) return { x: 0, y: 0 }
  const centerX = bounds.left + bounds.width / 2
  const centerY = bounds.top + bounds.height * 0.44
  return {
    x: clamp((clientX - centerX) / (bounds.width * 0.62), -1, 1),
    y: clamp((clientY - centerY) / (bounds.height * 0.52), -0.9, 0.9),
  }
}

/** 指数平滑，帧率变化时也能保持柔和、稳定的眼神移动。 */
export function smoothGaze(
  current: GazePoint,
  target: GazePoint,
  deltaMs: number,
  responseMs = 110,
): GazePoint {
  const alpha = 1 - Math.exp(-Math.max(0, deltaMs) / Math.max(16, responseMs))
  return {
    x: current.x + (target.x - current.x) * alpha,
    y: current.y + (target.y - current.y) * alpha,
  }
}
