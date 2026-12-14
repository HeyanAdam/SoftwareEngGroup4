/**
 * 口型脉冲总线
 *
 * 为什么用事件而不是 import runtime：
 * 聊天页只负责「念到哪个词了」，不应该为了一个脉冲把 pixi + Live2D 打进聊天包。
 * 说话方 dispatch，数字人组件自己监听并转给 runtime。
 */

export const PERSONA_MOUTH_EVENT = 'persona:mouth'

export function emitMouthPulse(): void {
  if (typeof window === 'undefined') return
  window.dispatchEvent(new CustomEvent(PERSONA_MOUTH_EVENT))
}

export function onMouthPulse(handler: () => void): () => void {
  if (typeof window === 'undefined') return () => {}
  const listener = (): void => handler()
  window.addEventListener(PERSONA_MOUTH_EVENT, listener)
  return () => window.removeEventListener(PERSONA_MOUTH_EVENT, listener)
}