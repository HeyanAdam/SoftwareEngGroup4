import { describe, expect, it, vi } from 'vitest'
import {
  READ_KEEP_LIMIT,
  READ_STORAGE_KEY,
  loadReadIds,
  markAllReadIds,
  markReadId,
  saveReadIds,
  type ReadStorage,
} from '../readState'

function fakeStorage(initial?: string, throwOnWrite = false): ReadStorage & { value: string | null } {
  const box = {
    value: initial ?? null,
    getItem: (key: string) => (key === READ_STORAGE_KEY ? box.value : null),
    setItem: (key: string, value: string) => {
      if (throwOnWrite) throw new Error('QuotaExceededError')
      if (key === READ_STORAGE_KEY) box.value = value
    },
  }
  return box
}

describe('通知已读状态', () => {
  it('没有存过任何东西时给空集合', () => {
    expect(loadReadIds(fakeStorage()).size).toBe(0)
  })

  it('脏数据被丢弃：非数组、字符串、负数、小数都不认', () => {
    const storage = fakeStorage(JSON.stringify(['7', -1, 1.5, 0, 12, 34]))
    expect([...loadReadIds(storage)]).toEqual([12, 34])
  })

  it('JSON 坏掉时返回空集合而不是抛错', () => {
    expect(loadReadIds(fakeStorage('{not json')).size).toBe(0)
  })

  it('存储不可用时降级为空集合，页面不崩', () => {
    expect(loadReadIds(null).size).toBe(0)
    expect(() => saveReadIds([1, 2], null)).not.toThrow()
  })

  it('写入时只保留最近 200 条', () => {
    const storage = fakeStorage()
    saveReadIds(Array.from({ length: READ_KEEP_LIMIT + 20 }, (_, i) => i + 1), storage)
    const saved = JSON.parse(storage.value ?? '[]') as number[]
    expect(saved).toHaveLength(READ_KEEP_LIMIT)
    expect(saved[0]).toBe(21)
    expect(saved[saved.length - 1]).toBe(READ_KEEP_LIMIT + 20)
  })

  it('写入失败不抛错（隐私模式）', () => {
    expect(() => saveReadIds([1], fakeStorage(undefined, true))).not.toThrow()
  })

  it('重复标记已读返回同一引用，避免多余重渲染', () => {
    const current = new Set([3])
    expect(markReadId(current, 3)).toBe(current)
    expect(markReadId(current, 4)).not.toBe(current)
    expect([...markReadId(current, 4)]).toEqual([3, 4])
  })

  it('非法 id 不写入', () => {
    const current = new Set<number>()
    expect(markReadId(current, 0)).toBe(current)
    expect(markReadId(current, -2)).toBe(current)
  })

  it('全部已读只新增未见过的 id', () => {
    const current = new Set([1, 2])
    const next = markAllReadIds(current, [2, 3, 4])
    expect([...next]).toEqual([1, 2, 3, 4])
    expect(markAllReadIds(next, [1, 2])).toBe(next)
  })

  it('写进去的能再读出来，跨会话保持已读', () => {
    const storage = fakeStorage()
    saveReadIds(markReadId(new Set(), 9), storage)
    expect(loadReadIds(storage).has(9)).toBe(true)
  })

  it('浏览器存储抛异常时读取不崩', () => {
    const broken: ReadStorage = {
      getItem: vi.fn(() => {
        throw new Error('SecurityError')
      }),
      setItem: vi.fn(),
    }
    expect(loadReadIds(broken).size).toBe(0)
  })
})
