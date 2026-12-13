/**
 * 拍照搜题的纯逻辑层：压缩、旋转、裁剪、状态机与任务轮询。
 *
 * <p>刻意把「canvas 操作」和「状态/轮询」分开：状态与轮询可以单测，
 * canvas 只在浏览器里跑，jsdom 没有实现也不需要替身。</p>
 */

import type {
  ImageQuestionTaskView,
  ImageTaskStatus,
  QuestionRecognition,
} from './imageQuestion.api'

/** 浏览器压缩参数（文档 9.2：最大边 1600px、JPEG 0.82） */
export const COMPRESS_MAX_EDGE = 1600
export const COMPRESS_QUALITY = 0.82
/** 置信度低于该值必须提示用户确认（文档 9.4） */
export const LOW_CONFIDENCE = 0.7

/** 输入区状态（文档 9.3 冻结） */
export type PickerStage =
  | 'IDLE'
  | 'SELECTED'
  | 'UPLOADING'
  | 'RECOGNIZING'
  | 'CONFIRMING'
  | 'READY_TO_SEND'
  | 'ERROR'

export interface PickerState {
  stage: PickerStage
  /** 0–100，上传与识别共用同一条进度条 */
  progress: number
  fileId: number | null
  taskId: number | null
  previewUrl: string | null
  errorMessage: string | null
  retryable: boolean
  recognition: QuestionRecognition | null
}

export function initialPickerState(): PickerState {
  return {
    stage: 'IDLE',
    progress: 0,
    fileId: null,
    taskId: null,
    previewUrl: null,
    errorMessage: null,
    retryable: false,
    recognition: null,
  }
}

export type PickerEvent =
  | { type: 'select'; previewUrl: string }
  | { type: 'uploadStart' }
  | { type: 'uploadProgress'; percent: number }
  | { type: 'uploaded'; fileId: number; previewUrl: string }
  | { type: 'recognizing'; taskId: number }
  | { type: 'taskUpdated'; view: ImageQuestionTaskView }
  | { type: 'confirm' }
  | { type: 'sent' }
  | { type: 'failed'; message: string; retryable?: boolean }
  | { type: 'reset' }

/** 纯状态机：页面只 dispatch，不自己 if/else 拼状态，避免出现“上传中还能发”的漏洞 */
export function pickerReducer(state: PickerState, event: PickerEvent): PickerState {
  switch (event.type) {
    case 'select':
      return {
        ...initialPickerState(),
        stage: 'SELECTED',
        previewUrl: event.previewUrl,
      }
    case 'uploadStart':
      return { ...state, stage: 'UPLOADING', progress: 0, errorMessage: null, retryable: false }
    case 'uploadProgress':
      return { ...state, progress: clamp(event.percent) }
    case 'uploaded':
      return {
        ...state,
        stage: 'RECOGNIZING',
        progress: 0,
        fileId: event.fileId,
        previewUrl: event.previewUrl,
      }
    case 'recognizing':
      return { ...state, stage: 'RECOGNIZING', taskId: event.taskId, errorMessage: null }
    case 'taskUpdated': {
      const view = event.view
      if (view.status === 'SUCCEEDED') {
        return {
          ...state,
          stage: 'CONFIRMING',
          progress: 100,
          taskId: view.taskId,
          fileId: view.fileId ?? state.fileId,
          recognition: view.recognition,
          errorMessage: null,
          retryable: false,
        }
      }
      if (view.status === 'FAILED' || view.status === 'CANCELLED') {
        return {
          ...state,
          stage: 'ERROR',
          progress: 100,
          errorMessage: view.errorMessage ?? '识别失败，请重试',
          retryable: view.retryable,
        }
      }
      return { ...state, stage: 'RECOGNIZING', progress: Math.max(state.progress, progressOf(view)) }
    }
    case 'confirm':
      return { ...state, stage: 'READY_TO_SEND' }
    case 'sent':
      return initialPickerState()
    case 'failed':
      return {
        ...state,
        stage: 'ERROR',
        errorMessage: event.message,
        retryable: event.retryable ?? true,
      }
    case 'reset':
      return initialPickerState()
    default:
      return state
  }
}

/** 排队/处理中转成进度百分比，让用户看到“还在动” */
export function progressOf(view: ImageQuestionTaskView): number {
  if (view.status === 'SUCCEEDED') return 100
  if (view.status === 'FAILED' || view.status === 'CANCELLED') return 100
  if (view.status === 'PROCESSING') return Math.max(30, Math.min(95, view.progress || 30))
  return 10
}

export function isBusy(state: PickerState): boolean {
  return state.stage === 'UPLOADING' || state.stage === 'RECOGNIZING'
}

export function canSend(state: PickerState): boolean {
  return state.stage === 'READY_TO_SEND' && state.taskId !== null
}

/** 低置信度必须提示确认 */
export function shouldWarnLowConfidence(confidence: number | null | undefined): boolean {
  if (confidence === null || confidence === undefined) return false
  return confidence < LOW_CONFIDENCE
}

/** 发送用的题干：用户改过就用改过的，否则用识别原文 */
export function buildQuestionText(
  recognition: QuestionRecognition | null,
  editedText: string,
): string {
  const edited = editedText.trim()
  if (edited) return edited
  return recognition?.questionText?.trim() ?? ''
}

export interface PollOptions {
  intervalMs?: number
  timeoutMs?: number
  /** 注入便于单测；默认用真实接口 */
  fetchTask: (taskId: number) => Promise<ImageQuestionTaskView>
  onUpdate?: (view: ImageQuestionTaskView) => void
  sleep?: (ms: number) => Promise<void>
  now?: () => number
}

export class TaskPollTimeoutError extends Error {
  constructor() {
    super('识别超时，请重试或更换更清晰的图片')
    this.name = 'TaskPollTimeoutError'
  }
}

/**
 * 轮询任务直到终态。默认 1 秒一次、最长 90 秒。
 * 识别失败是正常业务态：返回 FAILED 视图，不抛异常，由页面决定是否给重试按钮。
 */
export async function pollImageTask(
  taskId: number,
  options: PollOptions,
): Promise<ImageQuestionTaskView> {
  const interval = options.intervalMs ?? 1000
  const timeout = options.timeoutMs ?? 90_000
  const sleep = options.sleep ?? ((ms: number) => new Promise<void>((r) => setTimeout(r, ms)))
  const now = options.now ?? (() => Date.now())
  const started = now()

  for (;;) {
    const view = await options.fetchTask(taskId)
    options.onUpdate?.(view)
    if (view.status === 'SUCCEEDED' || view.status === 'FAILED' || view.status === 'CANCELLED') {
      return view
    }
    if (now() - started >= timeout) {
      throw new TaskPollTimeoutError()
    }
    await sleep(interval)
  }
}

/* ══════════════════════════════════════════════════════════════
 * 浏览器侧图像处理（canvas）
 * ══════════════════════════════════════════════════════════════ */

export interface ProcessedImage {
  blob: Blob
  width: number
  height: number
  filename: string
}

function loadImage(blob: Blob): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(blob)
    const image = new Image()
    image.onload = () => {
      URL.revokeObjectURL(url)
      resolve(image)
    }
    image.onerror = () => {
      URL.revokeObjectURL(url)
      reject(new Error('图片无法解析，请更换图片'))
    }
    image.src = url
  })
}

function toBlob(canvas: HTMLCanvasElement): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (value) => (value ? resolve(value) : reject(new Error('图片处理失败'))),
      'image/jpeg',
      COMPRESS_QUALITY,
    )
  })
}

/** 压缩：最大边 1600px、JPEG 0.82，同时去掉 EXIF（重新编码即丢弃） */
export async function compressImage(blob: Blob, maxEdge = COMPRESS_MAX_EDGE): Promise<ProcessedImage> {
  const image = await loadImage(blob)
  const scale = Math.min(1, maxEdge / Math.max(image.width, image.height))
  const width = Math.max(1, Math.round(image.width * scale))
  const height = Math.max(1, Math.round(image.height * scale))
  const canvas = document.createElement('canvas')
  canvas.width = width
  canvas.height = height
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('当前浏览器不支持图片处理')
  ctx.fillStyle = '#ffffff'
  ctx.fillRect(0, 0, width, height)
  ctx.drawImage(image, 0, 0, width, height)
  return { blob: await toBlob(canvas), width, height, filename: `question-${Date.now()}.jpg` }
}

/** 旋转：90 度整数倍，宽高互换 */
export async function rotateImage(blob: Blob, degrees: 90 | 180 | 270): Promise<ProcessedImage> {
  const image = await loadImage(blob)
  const swap = degrees === 90 || degrees === 270
  const width = swap ? image.height : image.width
  const height = swap ? image.width : image.height
  const canvas = document.createElement('canvas')
  canvas.width = width
  canvas.height = height
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('当前浏览器不支持图片处理')
  ctx.translate(width / 2, height / 2)
  ctx.rotate((degrees * Math.PI) / 180)
  ctx.drawImage(image, -image.width / 2, -image.height / 2)
  return { blob: await toBlob(canvas), width, height, filename: `question-${Date.now()}.jpg` }
}

/**
 * 裁剪：以画面中心为锚点按 zoom 放大后截取整块画布。
 * zoom=1 表示不裁剪；1.5 表示放大 1.5 倍取中间区域，用来把题目裁到正中。
 */
export async function cropImage(blob: Blob, zoom = 1): Promise<ProcessedImage> {
  const image = await loadImage(blob)
  const safeZoom = Math.min(3, Math.max(1, zoom))
  const cropWidth = Math.round(image.width / safeZoom)
  const cropHeight = Math.round(image.height / safeZoom)
  const offsetX = Math.round((image.width - cropWidth) / 2)
  const offsetY = Math.round((image.height - cropHeight) / 2)
  const canvas = document.createElement('canvas')
  canvas.width = cropWidth
  canvas.height = cropHeight
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('当前浏览器不支持图片处理')
  ctx.drawImage(image, offsetX, offsetY, cropWidth, cropHeight, 0, 0, cropWidth, cropHeight)
  return { blob: await toBlob(canvas), width: cropWidth, height: cropHeight, filename: `question-${Date.now()}.jpg` }
}

function clamp(value: number): number {
  if (!Number.isFinite(value)) return 0
  return Math.min(100, Math.max(0, Math.round(value)))
}

/** 状态对应的中文提示，集中一处避免各页面写不一致 */
export function stageText(stage: PickerStage): string {
  switch (stage) {
    case 'SELECTED':
      return '已选择图片，可旋转或裁剪后识别'
    case 'UPLOADING':
      return '正在上传图片…'
    case 'RECOGNIZING':
      return '正在识别题目…'
    case 'CONFIRMING':
      return '请确认识别结果后发送'
    case 'READY_TO_SEND':
      return '确认无误，发送给 AI 讲解'
    case 'ERROR':
      return '识别未成功，可重试或更换图片'
    default:
      return '拍照或选择题目图片'
  }
}

export function statusLabel(status: ImageTaskStatus): string {
  switch (status) {
    case 'QUEUED':
      return '排队中'
    case 'PROCESSING':
      return '识别中'
    case 'SUCCEEDED':
      return '识别完成'
    case 'FAILED':
      return '识别失败'
    case 'CANCELLED':
      return '已取消'
    default:
      return status
  }
}