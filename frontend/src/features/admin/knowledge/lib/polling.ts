/**
 * 处理状态轮询（成员 C 文档 §10）：
 * 1. 只在存在处理中任务时轮询；2. 3～5 秒一次；3. 页面隐藏时暂停；
 * 4. 全部进入 READY/FAILED 后停止；5. 卸载后清理定时器；6. 前一次未完成不重复发请求。
 */
import { PROCESSING_STATUSES } from './status'
import type { DocProcessStatus, KnowledgeDocument } from '../types'

/** 轮询间隔：4 秒，落在契约要求的 3～5 秒区间内 */
export const POLL_INTERVAL_MS = 4000

/** 是否还有文档处于处理中 */
export function needsPolling(
  documents: Array<{ status: DocProcessStatus }>,
): boolean {
  return documents.some((doc) => PROCESSING_STATUSES.includes(doc.status))
}

/** 只取处理中的文档（处理任务面板与轮询共用） */
export function pickProcessingDocuments(
  documents: KnowledgeDocument[],
): KnowledgeDocument[] {
  return documents.filter((doc) => PROCESSING_STATUSES.includes(doc.status))
}

export interface PollControllerOptions {
  /** 返回 false 时本轮结束后不再续期 */
  shouldContinue: () => boolean
  /** 一次拉取动作 */
  run: () => Promise<void>
  intervalMs?: number
  /** 页面是否隐藏，默认读 document.hidden */
  isHidden?: () => boolean
}

export interface PollController {
  start: () => void
  stop: () => void
  isRunning: () => boolean
  /** 立即执行一轮（测试与「刷新」按钮共用） */
  tickNow: () => Promise<void>
  /** 停止并移除 visibilitychange 监听 */
  dispose: () => void
}

/**
 * 轮询控制器。
 * 关键点：inFlight 标记保证上一次请求没回来时不会叠加新请求；
 * 页面隐藏时跳过本轮，但仍保留定时器，可见后自动恢复。
 */
export function createPollController(options: PollControllerOptions): PollController {
  const intervalMs = options.intervalMs ?? POLL_INTERVAL_MS
  const isHidden = options.isHidden ?? (() => document.hidden)

  let timer: ReturnType<typeof setTimeout> | null = null
  let disposed = false
  let inFlight = false

  function clearTimer(): void {
    if (timer !== null) {
      clearTimeout(timer)
      timer = null
    }
  }

  function schedule(): void {
    if (disposed) return
    clearTimer()
    timer = setTimeout(() => {
      timer = null
      void tickNow()
    }, intervalMs)
  }

  async function tickNow(): Promise<void> {
    if (disposed) return
    if (inFlight) return
    if (!options.shouldContinue()) {
      stop()
      return
    }
    if (isHidden()) {
      // 页面不可见：不请求，但保持轮询心跳，回到前台立即补一轮
      schedule()
      return
    }

    inFlight = true
    try {
      await options.run()
    } finally {
      inFlight = false
    }

    if (!disposed && options.shouldContinue()) {
      schedule()
    }
  }

  function start(): void {
    if (disposed) return
    if (timer !== null || inFlight) return
    schedule()
  }

  function stop(): void {
    clearTimer()
  }

  function isRunning(): boolean {
    return timer !== null || inFlight
  }

  function onVisibilityChange(): void {
    if (disposed) return
    if (!document.hidden && timer === null && options.shouldContinue()) {
      void tickNow()
    }
  }

  document.addEventListener('visibilitychange', onVisibilityChange)

  function dispose(): void {
    disposed = true
    stop()
    document.removeEventListener('visibilitychange', onVisibilityChange)
  }

  return { start, stop, isRunning, tickNow, dispose }
}
