/**
 * Live2D 运行时（Pixi Application + Live2DModel 的唯一持有者）
 *
 * 三条硬规则：
 * 1. 每个当前可见的数字人占一个 WebGL 实例；完整页与桌宠不会同时显示。
 *    切换路由时组件销毁并释放，避免多实例长期占用 GPU；
 * 2. Cubism Core 必须自托管。Live2D 授权不允许把 core 放公共 CDN，
 *    所以这里按需注入 /live2d/core/live2dcubismcore.js，失败就走降级头像；
 * 3. 没有 core、模型 404、WebGL 不可用，一律抛错给上层，由组件切到 AvatarFallback，
 *    绝不能让数字人区域变成白屏。
 */

import { Application, extensions } from 'pixi.js'
/*
 * 渲染引擎不能在模块顶层静态 import：
 * 它在模块求值阶段就直接读 window.Live2DCubismCore，而 Core 是运行时注入的 <script>。
 * 静态导入会让求值早于 Core 加载，直接抛
 * "Could not find Cubism runtime"，数字人永远不显示。
 * 所以先注入 Core，再 await import(...)。
 */
import type { Live2DModel as Live2DModelType } from 'untitled-pixi-live2d-engine/cubism'
import { CUBISM_CORE_PATH, resolveModelConfig } from './modelMap'
import {
  ACTION_GROUP_CANDIDATES,
  IDLE_GROUP_CANDIDATES,
  LIVE2D_PARAMS,
  pickMotionGroup,
  resolveMotionPlan,
} from './motionMap'
import { createMouthDriver, type MouthDriver } from './lipsync'
import { gazeFromPointer, smoothGaze, type GazePoint } from './gaze'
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

type EngineModule = typeof import('untitled-pixi-live2d-engine/cubism')

/** 只用到 coreModel 的一小撮方法，类型收窄避免把整个 Cubism 类型带进来 */
interface CoreModelLike {
  setParameterValueById: (id: string, value: number, weight?: number) => void
}

/** MotionPriority.NONE / IDLE / NORMAL / FORCE = 0 / 1 / 2 / 3，引擎按数字比较 */
const PRIORITY_IDLE = 1
const PRIORITY_NORMAL = 2

let engineModule: Promise<EngineModule> | null = null

/** Core 就绪后再加载渲染引擎，并保证插件只注册一次 */
export function loadLive2DEngine(): Promise<EngineModule> {
  if (!engineModule) {
    engineModule = import('untitled-pixi-live2d-engine/cubism').then((module) => {
      extensions.add(module.Live2DPlugin)
      return module
    })
  }
  return engineModule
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
  private model: Live2DModelType | null = null
  private mouth: MouthDriver | null = null
  private mode: PersonaMode = 'gentle'
  private state: PersonaSpeechState = 'idle'
  private groups: string[] = []
  private elapsedMs = 0
  private gazeTarget: GazePoint = { x: 0, y: 0 }
  private gazeCurrent: GazePoint = { x: 0, y: 0 }
  private gazeTrackingAttached = false
  private modelConfig = resolveModelConfig(undefined)
  /** 模型原始画布尺寸（scale = 1 时的 CSS 像素） */
  private modelSize: { width: number; height: number } | null = null
  private disposed = false
  private tickerHandler = (ticker: { deltaMS: number }): void => {
    this.onTick(ticker.deltaMS)
  }
  private pointerMoveHandler = (event: PointerEvent): void => {
    if (event.pointerType === 'touch' || this.prefersReducedMotion()) return
    const canvas = this.canvas
    if (!canvas) return
    this.gazeTarget = gazeFromPointer(event.clientX, event.clientY, canvas.getBoundingClientRect())
  }
  private pointerOutHandler = (event: PointerEvent): void => {
    if (event.relatedTarget === null) this.gazeTarget = { x: 0, y: 0 }
  }
  private windowBlurHandler = (): void => {
    this.gazeTarget = { x: 0, y: 0 }
  }

  /** 失败原因，组件据此决定降级文案 */
  error = ''

  get canvas(): HTMLCanvasElement | null {
    return this.app ? (this.app.canvas as HTMLCanvasElement) : null
  }

  get ready(): boolean {
    return Boolean(this.app && this.model)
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
      // 顺序不能反：Core 先进 window，渲染引擎才允许被求值
      const { Live2DModel } = await loadLive2DEngine()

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

      const model = await Live2DModel.from(config.modelPath)
      if (this.disposed) {
        model.destroy()
        return false
      }
      app.stage.addChild(model)

      this.model = model
      this.modelConfig = config
      this.modelSize = this.measureModel(model)
      this.layout(options.width, options.height)
      this.groups = this.readGroups(model)

      this.mouth = createMouthDriver({
        apply: (value) => this.applyMouth(value),
        // 没有 onboundary 的浏览器靠合成开合兜底
        synthetic: typeof SpeechSynthesisUtterance !== 'undefined'
          && !('onboundary' in SpeechSynthesisUtterance.prototype),
      })

      app.ticker.add(this.tickerHandler)
      this.attachGazeTracking()
      this.applyMode(false)
      this.applyState()
      return true
    } catch (error) {
      this.error = error instanceof Error ? error.message : '数字人加载失败'
      this.destroy()
      return false
    }
  }

  setMode(mode: PersonaMode): void {
    const changed = this.mode !== mode
    this.mode = mode
    if (changed) this.elapsedMs = 0
    this.applyMode(changed)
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

  /** 量一次原始尺寸，之后排版都基于它，避免每次 resize 重复测量 */
  private measureModel(model: Live2DModelType): { width: number; height: number } {
    const scale = model.scale.x
    if (scale !== 1) model.scale.set(1)
    const size = { width: model.width || 1, height: model.height || 1 }
    if (scale !== 1) model.scale.set(scale)
    return size
  }

  /**
   * 模型排版：整模按「刚好装进画框」缩放后再乘配置倍率。
   * 引擎自己会把模型居中绘制，所以位置固定不动，只调 scale ——
   * 一旦额外改 position，模型会被推偏出画框（实测）。
   */
  private layout(width: number, height: number): void {
    if (!this.model || !this.modelSize) return
    const { width: modelWidth, height: modelHeight } = this.modelSize
    if (!modelWidth || !modelHeight || width <= 0 || height <= 0) return
    const fit = Math.min(width / modelWidth, height / modelHeight) * this.modelConfig.scale
    this.model.scale.set(fit)
    this.model.anchor.set(0, 0)
    this.model.position.set(0, 0)
  }

  resize(width: number, height: number): void {
    if (!this.app || !this.model) return
    if (width <= 0 || height <= 0) return
    this.app.renderer.resize(width, height)
    this.layout(width, height)
  }

  /** 把同一张 canvas 搬到另一个容器：完整页 ↔ 桌宠，不重建模型 */
  moveTo(host: HTMLElement): void {
    const canvas = this.canvas
    if (!canvas || canvas.parentElement === host) return
    host.appendChild(canvas)
  }

  destroy(): void {
    this.disposed = true
    this.detachGazeTracking()
    this.gazeTarget = { x: 0, y: 0 }
    this.gazeCurrent = { x: 0, y: 0 }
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
    this.model = null
    this.groups = []
  }

  private readGroups(model: Live2DModelType): string[] {
    const manager = (model.internalModel as unknown as {
      motionManager?: { definitions?: Record<string, unknown> }
    }).motionManager
    const definitions = manager?.definitions
    if (!definitions) return []
    return Object.keys(definitions)
  }

  private coreModel(): CoreModelLike | null {
    const coreModel = (this.model?.internalModel as unknown as { coreModel?: unknown })?.coreModel
    return (coreModel as CoreModelLike) ?? null
  }

  private prefersReducedMotion(): boolean {
    return typeof window !== 'undefined'
      && typeof window.matchMedia === 'function'
      && window.matchMedia('(prefers-reduced-motion: reduce)').matches
  }

  private attachGazeTracking(): void {
    if (this.gazeTrackingAttached || typeof window === 'undefined') return
    window.addEventListener('pointermove', this.pointerMoveHandler, { passive: true })
    window.addEventListener('pointerout', this.pointerOutHandler)
    window.addEventListener('blur', this.windowBlurHandler)
    this.gazeTrackingAttached = true
  }

  private detachGazeTracking(): void {
    if (!this.gazeTrackingAttached || typeof window === 'undefined') return
    window.removeEventListener('pointermove', this.pointerMoveHandler)
    window.removeEventListener('pointerout', this.pointerOutHandler)
    window.removeEventListener('blur', this.windowBlurHandler)
    this.gazeTrackingAttached = false
  }

  private applyMode(playTransition: boolean): void {
    if (!this.model) return
    if (!playTransition) return
    // 当前学生模型没有独立表情表，但真实存在 TapBody/Use 动作组。切换模式时播放一次互动动作，
    // 随后的持续差异由 onTick 中的参数预设维持。
    const actionGroup = pickMotionGroup(this.groups, ACTION_GROUP_CANDIDATES)
    if (actionGroup) void this.model.motion(actionGroup, 0, PRIORITY_NORMAL)
  }

  private applyState(): void {
    if (!this.model) return
    const plan = resolveMotionPlan(this.mode, this.state)

    if (this.state === 'speaking') {
      this.mouth?.start()
    } else {
      this.mouth?.stop()
    }

    const actionGroup = pickMotionGroup(this.groups, ACTION_GROUP_CANDIDATES)
    const idleGroup = pickMotionGroup(this.groups, IDLE_GROUP_CANDIDATES)
    // 状态需要动作就优先互动组，否则回待机组；全都没有就不播，不报错
    const group = plan.actionGroup ? (actionGroup ?? idleGroup) : idleGroup
    if (!group) return

    void this.model.motion(
      group,
      0,
      plan.actionGroup && actionGroup ? PRIORITY_NORMAL : PRIORITY_IDLE,
    )
  }

  private onTick(deltaMs: number): void {
    const coreModel = this.coreModel()
    if (!coreModel) return
    this.elapsedMs += deltaMs
    const plan = resolveMotionPlan(this.mode, this.state)
    const visual = plan.visual
    // speed 是真实的待机节奏：三种模式使用不同参数频率，而不只是换标签颜色。
    const seconds = (this.elapsedMs / 1000) * visual.speed
    const breathWave = Math.sin(seconds * Math.PI * 2 * visual.breathHz)
    const swayWave = Math.sin(seconds * Math.PI * 2 * visual.breathHz * 0.5)
    const nod = visual.headAngleY + breathWave * visual.nodAmplitude + plan.angleY * 8
    const sway = visual.headAngleZ + swayWave * visual.swayAmplitude
    const bodySway = visual.bodyAngleZ + swayWave * visual.swayAmplitude * 0.7
    const focusBrow = this.state === 'thinking' ? -0.08 : 0
    let gazeDestination = this.gazeTarget
    if (this.prefersReducedMotion()) {
      gazeDestination = { x: 0, y: 0 }
    } else if (this.state === 'thinking') {
      gazeDestination = { x: 0.25, y: 0.82 }
    } else if (this.state === 'listening') {
      gazeDestination = { x: this.gazeTarget.x * 0.55, y: this.gazeTarget.y * 0.55 }
    }
    this.gazeCurrent = smoothGaze(this.gazeCurrent, gazeDestination, deltaMs)

    // 视线以眼球参数为主，头部只轻微跟随，避免整个人物跟着鼠标晃动。
    coreModel.setParameterValueById(LIVE2D_PARAMS.eyeBallX, this.gazeCurrent.x, 0.94)
    coreModel.setParameterValueById(LIVE2D_PARAMS.eyeBallY, this.gazeCurrent.y, 0.94)
    coreModel.setParameterValueById(LIVE2D_PARAMS.angleX, this.gazeCurrent.x * 5, 0.34)
    coreModel.setParameterValueById(LIVE2D_PARAMS.angleY, nod + this.gazeCurrent.y * 3, 0.68)
    coreModel.setParameterValueById(LIVE2D_PARAMS.angleZ, sway, 0.68)
    coreModel.setParameterValueById(LIVE2D_PARAMS.bodyAngleZ, bodySway, 0.64)
    coreModel.setParameterValueById(LIVE2D_PARAMS.browLeftY, visual.browY + focusBrow, 0.82)
    coreModel.setParameterValueById(LIVE2D_PARAMS.browRightY, visual.browY + focusBrow, 0.82)
    coreModel.setParameterValueById(LIVE2D_PARAMS.eyeLeftSmile, visual.eyeSmile, 0.82)
    coreModel.setParameterValueById(LIVE2D_PARAMS.eyeRightSmile, visual.eyeSmile, 0.82)
    coreModel.setParameterValueById(LIVE2D_PARAMS.mouthForm, visual.mouthForm, 0.76)
    this.mouth?.tick(deltaMs)
  }

  private applyMouth(value: number): void {
    const coreModel = this.coreModel()
    if (!coreModel) return
    // weight 1：口型必须盖过动作里自带的口型曲线，否则念到一半嘴会自己合上
    coreModel.setParameterValueById(LIVE2D_PARAMS.mouthOpen, value, 1)
  }
}
