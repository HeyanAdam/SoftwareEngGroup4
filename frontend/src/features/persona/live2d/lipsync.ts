/**
 * 口型驱动
 *
 * 硬约束：浏览器 speechSynthesis 拿不到音频流，接不进 AnalyserNode，
 * easy-live2d 自带的 playVoice 口型又要求音频文件。所以只能这样驱动：
 *
 * 1. 首选 onboundary（词边界）—— 每念到一个词打一次脉冲，脉冲经指数衰减画出张嘴曲线；
 * 2. Safari 没有 onboundary，退化为固定频率的合成开合（synthetic = true），
 *    看起来略机械但不会出现「有声无动作」。
 *
 * 值最终写进 ParamMouthOpenY，由 runtime 每帧调用 apply。
 */

export interface MouthDriverOptions {
  /** 每帧把嘴型值（0~1）写进模型参数 */
  apply: (value: number) => void
  /** true：没有 onboundary，用合成开合兜底 */
  synthetic?: boolean
}

export interface MouthDriver {
  /** 收到一次词边界脉冲 */
  pulse: () => void
  start: () => void
  stop: () => void
  /** 每帧调用，deltaMs 来自 Pixi ticker */
  tick: (deltaMs: number) => void
  readonly value: number
}

/** 脉冲衰减时间常数（ms）：越大嘴合得越慢 */
const DECAY_MS = 160
/** 合成模式的张口频率（Hz） */
const SYNTHETIC_HZ = 3.6

export function createMouthDriver(options: MouthDriverOptions): MouthDriver {
  const synthetic = options.synthetic === true
  let envelope = 0
  let elapsed = 0
  let running = false
  let current = 0

  function emit(value: number): void {
    current = value
    options.apply(value)
  }

  return {
    get value() {
      return current
    },
    pulse: () => {
      if (!running) return
      envelope = 1
    },
    start: () => {
      running = true
      envelope = synthetic ? 1 : 0
      elapsed = 0
    },
    stop: () => {
      running = false
      envelope = 0
      elapsed = 0
      emit(0)
    },
    tick: (deltaMs: number) => {
      if (!running) {
        if (current !== 0) emit(0)
        return
      }
      elapsed += deltaMs
      if (synthetic) {
        // 合成开合：保证任何时候都在动，不依赖 onboundary
        const wave = (Math.sin((elapsed / 1000) * Math.PI * 2 * SYNTHETIC_HZ) + 1) / 2
        emit(0.15 + wave * 0.75)
        return
      }
      if (envelope > 0) {
        envelope = Math.max(0, envelope - deltaMs / DECAY_MS)
      }
      // 叠加一个快速抖动，避免每次都是一模一样的张嘴曲线
      const flutter = 0.75 + 0.25 * Math.sin((elapsed / 1000) * Math.PI * 2 * 7)
      emit(envelope * flutter)
    },
  }
}