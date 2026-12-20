import { describe, expect, it } from 'vitest'
import { formatWrongAt } from '../utils'

describe('formatWrongAt', () => {
  it('把 ISO 时间显示为日期与分钟', () => {
    expect(formatWrongAt('2026-12-20T15:31:15+08:00')).toBe('2026-12-20 15:31')
  })

  it('缺失时显示占位符，无法识别的值原样返回', () => {
    expect(formatWrongAt(null)).toBe('—')
    expect(formatWrongAt('稍后')).toBe('稍后')
  })
})
