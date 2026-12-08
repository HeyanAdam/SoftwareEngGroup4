/**
 * Live2D 运行时（Pixi Application + Live2DSprite 的唯一持有者）
 *
 * 三条硬规则：
 * 1. 全站只有一个 WebGL 实例。完整页和右下角桌宠共用同一张 canvas，
 *    换位置用 moveTo(host) 搬 DOM，不重建模型（重建等于重新下几 MB 纹理）；
 * 2. Cubism Core 必须自托管。Live2D 授权不允许把 core 放公共 CDN，
 *    所以这里按需注入 /live2d/core/live2dcubismcore.js，失败就走降级头像；
 * 3. 没有 core、模型 404、WebGL 不可用，一律抛错给上层，由组件切到 AvatarFallback，
 *    绝不能让数字人区域变成白屏。
 */

import { Application } from 'pixi.js'
import { Config, Live2DSprite, Priority } from 'easy-live2d'
import { CUBISM_CORE_PATH, resolveModelConfig } from './modelMap'
import {
  IDLE_GROUP_CANDIDATES,
  LIVE2D_PARAMS,
  pickExpression,
  pickMotionGroup,
  resolveMotionPlan,
} from './motionMap'
import { createMouthDriver, type MouthDriver } from './lipsync'
import type { PersonaMode, PersonaSpeechState } from '../types'

export interface RuntimeInitOptions {
  host: HTMLElement
  avatarKey: string
  mode: PersonaMode
  state: PersonaSpeechState
  width: number
  height: number
}

interface CubismCoreScope {
  Live2DCubismCore?: unknown
}

let corePromise: Promise<boolean> | null = null

export function isCubismCoreReady(): boolean {
  if (typeof window === 'undefined') return false
  return (window as unknown as CubismCoreScope).Live2DCubismCore !== undefined
}

/** 按需注入 Cubism Core；同一个页面只加载一次 */
export function ensureCubismCore(path: string = CUBISM_CORE_PATH): Promise<boolean> {
  if (isCubismCoreReady()) return Promise.resolve(true)
  if (corePromise) return corePromise
  corePromise = new Promise<boolean>((resolve) => {
    const script = document.createElement('script')
    script.src = path
    script.async = true
    script.onload = () => resolve(isCubismCoreReady())
    script.onerror = () => resolve(false)
    document.head.appendChild(script)
  })
  return corePromise
}

/** WebGL 可用性：移动端老机型上这一步会失败，提前判断比运行时炸掉好 */
export function isWebGLAvailable(): boolean {
  if (typeof document === 'undefined') return false
  try {
    const canvas = document.createElement('canvas')
    return Boolean(canvas.getContext('webgl2') ?? canvas.getContext('webgl'))
  } catch {
    return false
  }
}

export class PersonaLive2DRuntime {
  private app: Application | null = null
  private sprite: Live2DSprite | null = null
  private mouth: MouthDriver | null = null
  private mode: PersonaMode = 'gentle'
  private state: PersonaSpeechState = 'idle'
  private groups: string[] = []
  private expressions: string[] = []
  private disposed = false
  private tickerHandler = (ticker: { deltaMS: number }): void => {
    this.onTick(ticker.deltaMS)
  }

  /** 失败原因，组件据此决定降级文案 */
  error = ''

  get canvas(): HTMLCanvasElement | null {
    return this.app ? (this.app.canvas as HTMLCanvasElement) : null
  }

  get ready(): boolean {
    return Boolean(this.app && this.sprite)
  }

  async init(options: RuntimeInitOptions): Promise<boolean> {
    this.mode = options.mode
    this.state = options.state

    if (!isWebGLAvailable()) {
      this.error = '当前浏览器未开启 WebGL，已切换为静态形象'
      return false
    }
    const coreReady = await ensureCubismCore()
    if (!coreReady) {
      this.error = '缺少 Live2D 运行库（public/live2d/core），已切换为静态形象'
      return false
    }

    const config = resolveModelConfig(options.avatarKey)
    try {
      const app = new Application()
      await app.init({
        backgroundAlpha: 0,
        antialias: true,
        autoDensity: true,
        resolution: Math.min(window.devicePixelRatio || 1, 2),
        width: options.width,
        height: options.height,
      })
      // canvas 不吃指针事件：拖拽与点击都交给外层容器，避免抢走 pointerdown
      app.canvas.style.pointerEvents = 'none'
      app.canvas.style.display = 'block'
      options.host.appendChild(app.canvas)
      this.app = app

      Config.MotionGroupIdle = 'Idle'
      Config.MouseFollow = false
      Config.MotionSound = false

      const sprite = new Live2DSprite({ modelPath: config.modelPath })
      sprite.width = options.width
      sprite.height = options.height
      app.stage.addChild(sprite)
      await sprite.ready
      if (this.disposed) return false

      this.sprite = sprite
      this.groups = Array.from(new Set(sprite.getMotions().map((motion) => motion.group)))
      this.expressions = sprite.getExpressions().map((item) => item.name)

      this.mouth = createMouthDriver({
        apply: (value) => this.applyMouth(value),
        // 没有 onboundary 的浏览器靠合成开合兜底
        synthetic: typeof SpeechSynthesisUtterance !== 'undefined'
          && !('onboundary' in SpeechSynthesisUtterance.prototype),
      })

      app.ticker.add(this.tickerHandler)
      this.applyMode()
      this.applyState()
      return true
    } catch (error) {
      this.error = error instanceof Error ? error.message : '数字人加载失败'
      this.destroy()
      return false
    }
  }

  setMode(mode: PersonaMode): void {
    this.mode = mode
    this.applyMode()
    this.applyState()
  }

  setState(state: PersonaSpeechState): void {
    if (this.state === state) return
    this.state = state
    this.applyState()
  }

  /** 说话时由 TTS 的 onboundary 调用 */
  pulseMouth(): void {
    this.mouth?.pulse()
  }

  resize(width: number, height: number): void {
    if (!this.app || !this.sprite) return
    if (width <= 0 || height <= 0) return
    this.app.renderer.resize(width, height)
    this.sprite.width = width
    this.sprite.height = height
  }

  /** 把同一张 canvas 搬到另一个容器：完整页 ↔ 桌宠，不重建模型 */
  moveTo(host: HTMLElement): void {
    const canvas = this.canvas
    if (!canvas || canvas.parentElement === host) return
    host.appendChild(canvas)
  }

  destroy(): void {
    this.disposed = true
    this.mouth?.stop()
    this.mouth = null
    try {
      if (this.app) {
        this.app.ticker.remove(this.tickerHandler)
        this.app.destroy({ removeView: true }, { children: true })
      }
    } catch {
      // 容器已被移除时 destroy 可能抛错，忽略即可
    }
    this.app = null
    this.sprite = null
    this.groups = []
    this.expressions = []
  }

  private applyMode(): void {
    if (!this.sprite) return
    const plan = resolveMotionPlan(this.mode, 'idle')
    const expression = pickExpression(this.expressions, plan.expression)
    if (expression) this.sprite.setExpression({ expressionId: expression })
  }

  private applyState(): void {
    if (!this.sprite) return
    const plan = resolveMotionPlan(this.mode, this.state)

    if (this.state === 'speaking') {
      this.mouth?.start()
    } else {
      this.mouth?.stop()
    }

    const actionGroup = pickMotionGroup(this.groups, [plan.actionGroup])
    const idleGroup = pickMotionGroup(this.groups, IDLE_GROUP_CANDIDATES)
    const group = actionGroup ?? idleGroup
    if (!group) return

    // 一次性动作（说话/倾听）用 Normal，待机用 Idle；组名对不上就不播，不报错
    void this.sprite.startMotion({
      group,
      no: 0,
      priority: actionGroup ? Priority.Normal : Priority.Idle,
    })
  }

  private onTick(deltaMs: number): void {
    if (!this.sprite) return
    const plan = resolveMotionPlan(this.mode, this.state)
    // thinking：目光与头部上移；参数用 weight 0.6 混入，避免完全盖掉动作
    this.sprite.setParameterValueById(LIVE2D_PARAMS.eyeBallY, plan.eyeBallY, 0.6)
    this.sprite.setParameterValueById(LIVE2D_PARAMS.angleY, plan.angleY, 0.6)
    this.mouth?.tick(deltaMs)
  }

  private applyMouth(value: number): void {
    if (!this.sprite) return
    // weight 1：口型必须盖过动作里自带的口型曲线，否则念到一半嘴会自己合上
    this.sprite.setParameterValueById(LIVE2D_PARAMS.mouthOpen, value, 1)
  }
}