/**
 * 复试作答录制封装（getUserMedia + MediaRecorder + 双倒计时）
 *
 * 设计要点：
 * 1. mime 依次探测 'video/webm;codecs=vp9,opus' → 'video/webm' → ''（浏览器默认）；
 * 2. 权限拒绝 / 设备缺失抛可识别的 RecorderError（reason 字段），页面按 reason 给中文指引；
 * 3. remainingSeconds 用 ref 暴露，准备倒计时到 0 自动进入录制，录制倒计时到 0 自动停止；
 * 4. stop() 产出 Blob + durationSeconds（按实际录制时间戳计算，不是配置的 answerSeconds）；
 *    stop 后立即关闭摄像头轨道（录制指示灯熄灭），但保留 Blob 与预览地址供回看和提交；
 * 5. cleanup() 幂等：停所有 track、断开 MediaRecorder、revokeObjectURL 预览地址、清掉全部定时器。
 *    页面必须在「录制正常结束提交后 / 用户取消 / 上传失败退出 / onBeforeRouteLeave / onUnmounted」
 *    全部场景调用它。
 */

import { ref, type Ref } from 'vue'

/** MediaRecorder mime 探测顺序（契约固定） */
export const MIME_CANDIDATES: readonly string[] = ['video/webm;codecs=vp9,opus', 'video/webm', '']

/**
 * 依次探测可用的 mimeType，全不支持时返回 ''（交给浏览器默认编码）。
 * isTypeSupported 由调用方注入，便于单测。
 */
export function pickMimeType(isTypeSupported: (mime: string) => boolean): string {
  for (const candidate of MIME_CANDIDATES) {
    // '' 是兜底项，不作为探测目标
    if (candidate === '') break
    try {
      if (isTypeSupported(candidate)) return candidate
    } catch {
      // 个别实现的 isTypeSupported 对非法 mime 会抛异常，跳过继续探测
    }
  }
  return ''
}

/** 录制错误分类：页面按 reason 展示中文提示与指引 */
export type RecorderErrorReason =
  | 'unsupported'
  | 'insecure-context'
  | 'permission-denied'
  | 'device-missing'
  | 'device-busy'
  | 'unknown'

/** 环境不具备录制能力的原因（两者提示完全不同，不能混为一谈） */
export type UnsupportedReason = 'unsupported' | 'insecure-context'

const UNSUPPORTED_MESSAGES: Record<UnsupportedReason, string> = {
  unsupported: '当前浏览器不支持摄像头录制，请更换最新版 Chrome 或 Edge 浏览器。',
  'insecure-context':
    '当前访问地址不是安全上下文，浏览器禁止调用摄像头与麦克风。请改用 HTTPS 地址访问，或在本机用 http://localhost 打开后再录制。',
}

export class RecorderError extends Error {
  readonly reason: RecorderErrorReason

  constructor(reason: RecorderErrorReason, message: string) {
    super(message)
    this.name = 'RecorderError'
    this.reason = reason
  }
}

/** getUserMedia 异常 → 可识别的 RecorderError（中文指引） */
export function toRecorderError(error: unknown): RecorderError {
  const name = (error as { name?: string } | null)?.name ?? ''
  switch (name) {
    case 'NotAllowedError':
    case 'SecurityError':
      return new RecorderError(
        'permission-denied',
        '摄像头和麦克风权限被拒绝。请点击浏览器地址栏左侧的网站设置图标，允许本站访问摄像头和麦克风后重试；若系统层面禁用了权限，请先到操作系统设置中开启。',
      )
    case 'NotFoundError':
    case 'OverconstrainedError':
      return new RecorderError(
        'device-missing',
        '未检测到可用的摄像头或麦克风设备，请连接设备后刷新页面重试。',
      )
    case 'NotReadableError':
      return new RecorderError(
        'device-busy',
        '摄像头或麦克风正被其他应用占用，请关闭占用程序后重试。',
      )
    default:
      return new RecorderError(
        'unknown',
        (error as Error | null)?.message || '获取摄像头失败，请重试。',
      )
  }
}

/** 录制阶段：idle 未开始 / preparing 准备倒计时 / recording 录制中 / recorded 已产出结果 */
export type RecorderPhase = 'idle' | 'preparing' | 'recording' | 'recorded'

/** 录制产物：Blob + 实际录制秒数 + 本地预览地址（cleanup 时统一 revoke） */
export interface RecordingResult {
  blob: Blob
  durationSeconds: number
  previewUrl: string
  mimeType: string
}

export interface InterviewRecorderHandlers {
  /** 录制倒计时到 0 自动停止后回调（页面据此切换按钮态） */
  onAutoStop?: () => void
}

export class InterviewRecorder {
  /** 当前阶段（响应式，直接驱动模板） */
  readonly phase: Ref<RecorderPhase> = ref<RecorderPhase>('idle')

  /** 当前倒计时剩余秒数（准备 / 录制阶段共用，响应式） */
  readonly remainingSeconds: Ref<number> = ref(0)

  private readonly handlers: InterviewRecorderHandlers

  private stream: MediaStream | null = null
  private recorder: MediaRecorder | null = null
  private chunks: Blob[] = []
  private mimeType = ''
  private answerSeconds = 0
  private recordStartedAt = 0
  private tickTimer: ReturnType<typeof setInterval> | null = null
  private currentResult: RecordingResult | null = null
  private stopPromise: Promise<RecordingResult> | null = null
  private rejectStop: ((error: RecorderError) => void) | null = null

  constructor(handlers: InterviewRecorderHandlers = {}) {
    this.handlers = handlers
  }

  /** 最近一次录制结果（recorded 阶段非空；cleanup / cancel 后为 null） */
  get result(): RecordingResult | null {
    return this.currentResult
  }

  /** 当前环境是否具备录制能力 */
  isSupported(): boolean {
    return this.unsupportedReason() === null
  }

  /**
   * 不具备录制能力时的原因；null 表示可以录制。
   * 非安全上下文（局域网 HTTP）下浏览器直接不暴露 mediaDevices，
   * 与「浏览器不支持」必须分开提示，否则会把学生引到换浏览器这种无效动作上。
   */
  unsupportedReason(): UnsupportedReason | null {
    if (typeof navigator === 'undefined' || typeof MediaRecorder === 'undefined') {
      return 'unsupported'
    }
    if (!navigator.mediaDevices?.getUserMedia) {
      return typeof window !== 'undefined' && window.isSecureContext === false
        ? 'insecure-context'
        : 'unsupported'
    }
    return null
  }

  /** 实时画面流（preparing / recording 阶段用于 video.srcObject 预览） */
  getStream(): MediaStream | null {
    return this.stream
  }

  /**
   * 请求摄像头 + 麦克风。
   * 权限拒绝 / 设备缺失 / 浏览器不支持时抛 RecorderError（reason 可识别）。
   */
  async requestMedia(): Promise<MediaStream> {
    const unsupported = this.unsupportedReason()
    if (unsupported) {
      throw new RecorderError(unsupported, UNSUPPORTED_MESSAGES[unsupported])
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: true })
      this.stream = stream
      return stream
    } catch (error) {
      throw toRecorderError(error)
    }
  }

  /**
   * 启动流程：准备倒计时 prepareSeconds 秒 → 自动进入录制，录制 answerSeconds 秒后自动停止。
   * 需先 requestMedia() 成功。prepareSeconds 为 0 时立即开始录制。
   */
  start(prepareSeconds: number, answerSeconds: number): void {
    if (!this.stream) {
      throw new RecorderError('unknown', '尚未获得摄像头权限，请先请求媒体权限')
    }
    this.clearTimer()
    this.discardResult()
    this.stopPromise = null
    this.answerSeconds = Math.max(1, Math.floor(answerSeconds))
    this.phase.value = 'preparing'
    this.remainingSeconds.value = Math.max(0, Math.floor(prepareSeconds))
    if (this.remainingSeconds.value === 0) {
      this.beginRecording()
      return
    }
    this.tickTimer = setInterval(() => {
      this.remainingSeconds.value -= 1
      if (this.remainingSeconds.value <= 0) {
        this.clearTimer()
        this.beginRecording()
      }
    }, 1000)
  }

  private beginRecording(): void {
    const stream = this.stream
    if (!stream) return
    this.mimeType = pickMimeType((mime) => MediaRecorder.isTypeSupported(mime))
    const recorder = new MediaRecorder(
      stream,
      this.mimeType ? { mimeType: this.mimeType } : undefined,
    )
    this.recorder = recorder
    this.chunks = []
    recorder.ondataavailable = (event: BlobEvent) => {
      if (event.data && event.data.size > 0) this.chunks.push(event.data)
    }
    recorder.start(1000)
    this.recordStartedAt = Date.now()
    this.phase.value = 'recording'
    this.remainingSeconds.value = this.answerSeconds
    this.tickTimer = setInterval(() => {
      this.remainingSeconds.value -= 1
      if (this.remainingSeconds.value <= 0) {
        this.clearTimer()
        void this.stop()
          .then(() => this.handlers.onAutoStop?.())
          .catch(() => {
            // 与 cancel / cleanup 竞争时停止 Promise 会被拒绝，这里静默
          })
      }
    }, 1000)
  }

  /**
   * 停止录制并产出结果（自动到点与手动提前停止走同一入口，重复调用返回同一个 Promise）。
   * 停止后立即关闭摄像头轨道，但保留 Blob 与预览地址，直到 cleanup / cancel / 重新录制。
   */
  stop(): Promise<RecordingResult> {
    if (this.currentResult) return Promise.resolve(this.currentResult)
    if (this.stopPromise) return this.stopPromise
    const recorder = this.recorder
    if (!recorder) {
      return Promise.reject(new RecorderError('unknown', '录制尚未开始，无法停止'))
    }
    this.clearTimer()
    this.stopPromise = new Promise<RecordingResult>((resolve, reject) => {
      this.rejectStop = reject
      recorder.onstop = () => {
        this.rejectStop = null
        this.recorder = null
        try {
          const type = this.mimeType || recorder.mimeType || 'video/webm'
          const blob = new Blob(this.chunks, { type })
          const durationSeconds = Math.max(
            1,
            Math.round((Date.now() - this.recordStartedAt) / 1000),
          )
          const previewUrl = URL.createObjectURL(blob)
          this.currentResult = { blob, durationSeconds, previewUrl, mimeType: type }
          this.phase.value = 'recorded'
          this.remainingSeconds.value = 0
          // 录制结束即释放摄像头（指示灯熄灭），预览地址保留到 cleanup
          this.stopStreamTracks()
          resolve(this.currentResult)
        } catch (error) {
          this.phase.value = 'idle'
          reject(toRecorderError(error))
        }
      }
      try {
        if (recorder.state !== 'inactive') {
          recorder.stop()
        } else {
          // 轨道异常结束等场景 recorder 已 inactive，onstop 不会再触发，手动收尾
          recorder.onstop(new Event('stop'))
        }
      } catch {
        this.recorder = null
        this.rejectStop = null
        reject(new RecorderError('unknown', '停止录制失败，请重新录制'))
      }
    })
    return this.stopPromise
  }

  /** 用户取消 / 重新录制：丢弃当前结果并回到 idle，可再次 requestMedia + start */
  cancel(): void {
    this.clearTimer()
    const recorder = this.recorder
    this.recorder = null
    if (recorder) {
      recorder.ondataavailable = null
      recorder.onstop = null
      try {
        if (recorder.state !== 'inactive') recorder.stop()
      } catch {
        // 取消时停止失败无需上报
      }
    }
    this.chunks = []
    this.rejectPendingStop('录制已取消')
    this.discardResult()
    this.stopStreamTracks()
    this.phase.value = 'idle'
    this.remainingSeconds.value = 0
  }

  /**
   * 统一清理（幂等，可重复调用）：
   * 停所有 track、断开 MediaRecorder、revokeObjectURL 预览地址、清掉全部定时器。
   * 页面必须在录制正常结束提交后、用户取消、上传失败退出、路由离开、组件卸载时调用。
   */
  cleanup(): void {
    this.clearTimer()
    const recorder = this.recorder
    this.recorder = null
    if (recorder) {
      recorder.ondataavailable = null
      recorder.onstop = null
      try {
        if (recorder.state !== 'inactive') recorder.stop()
      } catch {
        // 清理阶段任何异常都吞掉，保证幂等不抛出
      }
    }
    this.chunks = []
    this.rejectPendingStop('录制器已清理')
    this.discardResult()
    this.stopStreamTracks()
    this.phase.value = 'idle'
    this.remainingSeconds.value = 0
  }

  private rejectPendingStop(message: string): void {
    const reject = this.rejectStop
    this.rejectStop = null
    this.stopPromise = null
    if (reject) reject(new RecorderError('unknown', message))
  }

  private discardResult(): void {
    const previewUrl = this.currentResult?.previewUrl
    this.currentResult = null
    if (previewUrl) {
      try {
        URL.revokeObjectURL(previewUrl)
      } catch {
        // revoke 失败不影响清理
      }
    }
  }

  private stopStreamTracks(): void {
    const stream = this.stream
    this.stream = null
    if (!stream) return
    for (const track of stream.getTracks()) {
      try {
        track.stop()
      } catch {
        // track 可能已停止，忽略
      }
    }
  }

  private clearTimer(): void {
    if (this.tickTimer !== null) {
      clearInterval(this.tickTimer)
      this.tickTimer = null
    }
  }
}
