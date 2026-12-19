import { describe, expect, it } from 'vitest'
import {
  getModeMeta,
  MOOD_OPTIONS,
  PERSONA_MODES,
  SPEECH_STATE_LABEL,
} from '../lib/persona.copy'

describe('三种伴学模式', () => {
  it('学霸 / 温柔 / 严管三套文案与主色互不相同', () => {
    const names = PERSONA_MODES.map((item) => item.name)
    expect(names).toEqual(['学霸模式', '温柔模式', '严管模式'])
    expect(new Set(PERSONA_MODES.map((item) => item.fallbackGreeting)).size).toBe(3)
    expect(new Set(PERSONA_MODES.map((item) => item.color)).size).toBe(3)
    expect(new Set(PERSONA_MODES.map((item) => item.description)).size).toBe(3)
  })

  it('未知模式回退温柔模式', () => {
    expect(getModeMeta('unknown' as never).mode).toBe('gentle')
  })
})

describe('打卡心情与状态文案', () => {
  it('四种心情选项齐全', () => {
    expect(MOOD_OPTIONS.map((item) => item.value)).toEqual(['great', 'good', 'normal', 'low'])
  })

  it('数字人三种状态都有中文标签', () => {
    expect(SPEECH_STATE_LABEL).toEqual({
      idle: '待机',
      thinking: '思考中…',
      speaking: '正在说…',
    })
  })
})
