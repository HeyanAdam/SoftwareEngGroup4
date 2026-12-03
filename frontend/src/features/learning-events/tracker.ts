import {
  LEARNING_EVENTS_BEACON_PATH,
  learningEventTransport,
} from './event.api'
import type {
  ClientLearningEventType,
  LearningEventBatchRequest,
  LearningEventInput,
  LearningEventPayload,
  LearningEventTransport,
  TrackerOptions,
} from './event.types'

const ALLOWED_EVENTS = new Set<ClientLearningEventType>([
  'SEARCH_SUBMITTED',
  'DOCUMENT_VIEWED',
  'RECOMMENDATION_IMPRESSION',
  'RECOMMENDATION_CLICKED',
  'RECOMMENDATION_ACCEPTED',
  'RECOMMENDATION_DISMISSED',
])

const SESSION_KEY = 'kaoyan.learning.session-id'
const IMPRESSION_PREFIX = 'kaoyan.learning.impression.'

export interface LearningEventTracker {
  track(eventType: ClientLearningEventType, input?: LearningEventInput): LearningEventPayload | null
  flush(): Promise<void>
  flushOnPageHide(): void
  queuedCount(): number
  start(): void
  stop(): void
}

export function createLearningEventTracker(options: TrackerOptions = {}): LearningEventTracker {
  const transport: LearningEventTransport = options.transport ?? learningEventTransport
  const flushIntervalMs = options.flushIntervalMs ?? 3_000
  const maxBatchSize = Math.min(20, options.maxBatchSize ?? 20)
  const maxQueueSize = Math.max(maxBatchSize, options.maxQueueSize ?? 200)
  const baseRetryDelayMs = options.baseRetryDelayMs ?? 3_000
  const maxRetryDelayMs = options.maxRetryDelayMs ?? 60_000
  const random = options.random ?? Math.random
  const now = options.now ?? (() => new Date())
  const eventIdFactory =
    options.eventIdFactory ??
    (() =>
      typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
        ? crypto.randomUUID()
        : `evt-${Date.now()}-${Math.random().toString(16).slice(2)}`)
  const storage =
    options.storage !== undefined
      ? options.storage
      : typeof sessionStorage !== 'undefined'
        ? sessionStorage
        : null

  let queue: LearningEventPayload[] = []
  let timer: ReturnType<typeof setTimeout> | null = null
  let retryAttempt = 0
  let flushing = false
  let started = false
  let lifecycleBound = false
  const sessionId = resolveSessionId(storage, options.sessionIdFactory)

  function schedule(delay = flushIntervalMs): void {
    if (!started || timer !== null || queue.length === 0) return
    timer = setTimeout(() => {
      timer = null
      void flush()
    }, delay)
  }

  async function flush(): Promise<void> {
    if (flushing || queue.length === 0) return
    flushing = true
    const batch = queue.slice(0, maxBatchSize)
    const batchIds = new Set(batch.map((event) => event.eventId))
    try {
      await transport.send({ sessionId, events: batch })
      queue = queue.filter((event) => !batchIds.has(event.eventId))
      retryAttempt = 0
    } catch {
      retryAttempt += 1
      const exponential = Math.min(maxRetryDelayMs, baseRetryDelayMs * 2 ** (retryAttempt - 1))
      const jittered = Math.round(exponential * (0.8 + random() * 0.4))
      schedule(jittered)
    } finally {
      flushing = false
      if (retryAttempt === 0) schedule()
    }
  }

  function track(
    eventType: ClientLearningEventType,
    input: LearningEventInput = {},
  ): LearningEventPayload | null {
    if (!ALLOWED_EVENTS.has(eventType)) return null
    if (eventType === 'RECOMMENDATION_IMPRESSION' && input.resourceId != null) {
      const key = `${IMPRESSION_PREFIX}${input.resourceId}`
      try {
        if (storage?.getItem(key)) return null
        storage?.setItem(key, '1')
      } catch {
        // 存储不可用时由队列中的 eventId 继续保证后端幂等。
      }
    }
    const payload: LearningEventPayload = {
      eventId: eventIdFactory(),
      eventType,
      occurredAt: now().toISOString(),
      subjectCode: input.subjectCode ?? null,
      knowledgePointId: input.knowledgePointId ?? null,
      resourceType: input.resourceType ?? null,
      resourceId: input.resourceId ?? null,
      durationMs: input.durationMs ?? null,
      metadata: input.metadata ?? {},
    }
    queue.push(payload)
    if (queue.length > maxQueueSize) queue = queue.slice(queue.length - maxQueueSize)
    schedule()
    return payload
  }

  function flushOnPageHide(): void {
    if (queue.length === 0) return
    const batches: LearningEventPayload[][] = []
    for (let index = 0; index < queue.length; index += maxBatchSize) {
      batches.push(queue.slice(index, index + maxBatchSize))
    }
    for (const events of batches) {
      const payload: LearningEventBatchRequest = { sessionId, events }
      try {
        // sendBeacon 不能设置 Authorization；同时使用 keepalive fetch 保证认证链可靠。
        if (typeof navigator !== 'undefined' && typeof navigator.sendBeacon === 'function') {
          navigator.sendBeacon(
            LEARNING_EVENTS_BEACON_PATH,
            new Blob([JSON.stringify(payload)], { type: 'application/json' }),
          )
        }
      } catch {
        // keepalive fetch 仍会继续补发。
      }
      void transport.send(payload, { keepalive: true }).catch(() => undefined)
    }
    queue = []
    if (timer !== null) {
      clearTimeout(timer)
      timer = null
    }
  }

  function onVisibilityChange(): void {
    if (typeof document !== 'undefined' && document.visibilityState === 'hidden') {
      flushOnPageHide()
    }
  }

  function start(): void {
    if (started) return
    started = true
    if (!lifecycleBound && typeof document !== 'undefined' && typeof window !== 'undefined') {
      document.addEventListener('visibilitychange', onVisibilityChange)
      window.addEventListener('pagehide', flushOnPageHide)
      lifecycleBound = true
    }
    schedule()
  }

  function stop(): void {
    started = false
    if (timer !== null) {
      clearTimeout(timer)
      timer = null
    }
  }

  function queuedCount(): number {
    return queue.length
  }

  return { track, flush, flushOnPageHide, queuedCount, start, stop }
}

function resolveSessionId(storage: Storage | null, factory?: () => string): string {
  try {
    const saved = storage?.getItem(SESSION_KEY)
    if (saved) return saved
  } catch {
    // 隐私模式回退到内存会话 ID。
  }
  const created =
    factory?.() ??
    (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `session-${Date.now()}-${Math.random().toString(16).slice(2)}`)
  try {
    storage?.setItem(SESSION_KEY, created)
  } catch {
    // 无法持久化时仍使用本页面的稳定值。
  }
  return created
}

export const learningTracker = createLearningEventTracker()
learningTracker.start()
