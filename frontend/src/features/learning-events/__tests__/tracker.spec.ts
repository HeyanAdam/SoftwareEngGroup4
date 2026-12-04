import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createLearningEventTracker } from '../tracker'
import type { LearningEventBatchRequest, LearningEventTransport } from '../event.types'

function memoryStorage(): Storage {
  const values = new Map<string, string>()
  return {
    get length() {
      return values.size
    },
    clear: () => values.clear(),
    getItem: (key: string) => values.get(key) ?? null,
    key: (index: number) => [...values.keys()][index] ?? null,
    removeItem: (key: string) => values.delete(key),
    setItem: (key: string, value: string) => values.set(key, value),
  }
}

describe('learning event tracker', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  it('按 20 条上限批量发送队列', async () => {
    const batches: LearningEventBatchRequest[] = []
    const transport: LearningEventTransport = {
      send: async (payload) => {
        batches.push(payload)
        return { accepted: payload.events.length, duplicated: 0 }
      },
    }
    const tracker = createLearningEventTracker({
      transport,
      storage: memoryStorage(),
      sessionIdFactory: () => 'session-1',
      eventIdFactory: (() => {
        let id = 0
        return () => `evt-${++id}`
      })(),
    })
    tracker.start()
    for (let index = 0; index < 25; index += 1) {
      tracker.track('RECOMMENDATION_CLICKED', {
        resourceType: 'RECOMMENDATION',
        resourceId: index + 1,
      })
    }
    await vi.advanceTimersByTimeAsync(3_000)
    expect(batches[0].events).toHaveLength(20)
    expect(tracker.queuedCount()).toBe(5)
    await vi.advanceTimersByTimeAsync(3_000)
    expect(batches[1].events).toHaveLength(5)
    expect(tracker.queuedCount()).toBe(0)
    tracker.stop()
  })

  it('同一会话同一推荐曝光只上报一次', () => {
    const tracker = createLearningEventTracker({
      transport: { send: async () => ({ accepted: 0, duplicated: 0 }) },
      storage: memoryStorage(),
      sessionIdFactory: () => 'session-1',
    })
    expect(
      tracker.track('RECOMMENDATION_IMPRESSION', {
        resourceType: 'RECOMMENDATION',
        resourceId: 12,
      }),
    ).not.toBeNull()
    expect(
      tracker.track('RECOMMENDATION_IMPRESSION', {
        resourceType: 'RECOMMENDATION',
        resourceId: 12,
      }),
    ).toBeNull()
    expect(tracker.queuedCount()).toBe(1)
    tracker.stop()
  })

  it('发送失败后指数退避且不丢事件', async () => {
    let calls = 0
    const transport: LearningEventTransport = {
      send: async () => {
        calls += 1
        if (calls === 1) throw new Error('offline')
        return { accepted: 1, duplicated: 0 }
      },
    }
    const tracker = createLearningEventTracker({
      transport,
      storage: memoryStorage(),
      baseRetryDelayMs: 1_000,
      random: () => 0.5,
    })
    tracker.start()
    tracker.track('SEARCH_SUBMITTED', { metadata: { keyword: '极限' } })
    await vi.advanceTimersByTimeAsync(3_000)
    expect(calls).toBe(1)
    expect(tracker.queuedCount()).toBe(1)
    await vi.advanceTimersByTimeAsync(1_000)
    expect(calls).toBe(2)
    expect(tracker.queuedCount()).toBe(0)
    tracker.stop()
  })
})
