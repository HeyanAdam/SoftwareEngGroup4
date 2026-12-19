// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  isPersonaReminder,
  isReading,
  isSpeechSynthesisSupported,
  markReading,
  reminderSpeechText,
  shouldAutoReadAnswer,
  shouldAutoSpeakReminder,
  shouldSpeakReminder,
  speakText,
  SPEECH_TEXT_LIMIT,
  stopSpeaking,
  stripForSpeech,
  type AutoSpeakEnv,
} from '../lib/speech'
import type { PersonaSettings } from '../types'
import type { UserNotification } from '../../notification/types'

function notification(overrides: Partial<UserNotification> = {}): UserNotification {
  return {
    id: 1,
    type: 'TASK_DUE',
    title: '任务将截止',
    content: '快去完成',
    ...overrides,
  } as unknown as UserNotification
}

const SETTINGS: PersonaSettings = {
  mode: 'gentle',
  voiceEnabled: true,
  autoRead: true,
  speechRate: 0.95,
}

const ENV: AutoSpeakEnv = {
  supported: true,
  pageVisible: true,
  speechState: 'idle',
}

describe('stripForSpeech 朗读文本清理', () => {
  it('去掉代码块与行内代码标记', () => {
    const text = '看这段：\n```js\nconst a = 1\n```\n以及 `inline` 写法'
    const result = stripForSpeech(text)
    expect(result).not.toContain('```')
    expect(result).not.toContain('const a = 1')
    expect(result).toContain('inline')
  })

  it('去掉公式分隔符与链接语法', () => {
    const result = stripForSpeech('公式 $$a^2+b^2=c^2$$ 和 $x$，见 [文档](https://x.com)')
    expect(result).not.toContain('$')
    expect(result).toContain('文档')
    expect(result).not.toContain('https://x.com')
  })

  it('去掉标题、引用、加粗标记', () => {
    const result = stripForSpeech('## 标题\n> 引用\n**重点**内容')
    expect(result).not.toContain('#')
    expect(result).not.toContain('>')
    expect(result).not.toContain('**')
    expect(result).toContain('重点内容')
  })
})

describe('语音能力检测（jsdom 无 speechSynthesis）', () => {
  it('不支持合成时返回 false', () => {
    expect(isSpeechSynthesisSupported()).toBe(false)
  })

  it('不支持时 speakText 不抛错，走 onError', () => {
    const onError = vi.fn()
    expect(() => speakText('你好', { rate: 1, onError })).not.toThrow()
    expect(onError).toHaveBeenCalled()
  })
})

describe('speakText 有 speechSynthesis 时', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  function stubSynthesis() {
    const cancel = vi.fn()
    const speak = vi.fn()
    vi.stubGlobal('speechSynthesis', { cancel, speak, getVoices: () => [] })
    class FakeUtterance {
      text: string
      lang = ''
      rate = 1
      voice: unknown = null
      onstart: (() => void) | null = null
      onend: (() => void) | null = null
      onerror: (() => void) | null = null
      constructor(text: string) {
        this.text = text
      }
    }
    vi.stubGlobal('SpeechSynthesisUtterance', FakeUtterance)
    return { cancel, speak }
  }

  it('朗读前先取消上一段，避免重叠', () => {
    const { cancel, speak } = stubSynthesis()
    speakText('第一段', { rate: 1 })
    expect(cancel).toHaveBeenCalledTimes(1)
    expect(speak).toHaveBeenCalledTimes(1)
  })

  it('超长文本截断到上限', () => {
    const { speak } = stubSynthesis()
    speakText('字'.repeat(SPEECH_TEXT_LIMIT + 500), { rate: 1 })
    const utterance = speak.mock.calls[0][0] as { text: string }
    expect(utterance.text.length).toBe(SPEECH_TEXT_LIMIT)
  })

  it('空白内容不朗读，走 onError', () => {
    const { speak } = stubSynthesis()
    const onError = vi.fn()
    speakText('   ', { rate: 1, onError })
    expect(speak).not.toHaveBeenCalled()
    expect(onError).toHaveBeenCalled()
  })

  it('stopSpeaking 在没有 API 时不抛错', () => {
    vi.stubGlobal('speechSynthesis', undefined)
    expect(() => stopSpeaking()).not.toThrow()
  })
})

describe('提醒配置表', () => {
  it('只有配置表里的通知类型驱动桌宠', () => {
    expect(isPersonaReminder(notification({ type: 'TASK_DUE' }))).toBe(true)
    expect(isPersonaReminder(notification({ type: 'DAILY_PLAN' }))).toBe(true)
    expect(isPersonaReminder(notification({ type: 'WEEKLY_REPORT' }))).toBe(false)
    expect(isPersonaReminder(null)).toBe(false)
  })

  it('每日计划只弹气泡，不自动朗读', () => {
    expect(shouldSpeakReminder(notification({ type: 'TASK_DUE' }))).toBe(true)
    expect(shouldSpeakReminder(notification({ type: 'TASK_OVERDUE' }))).toBe(true)
    expect(shouldSpeakReminder(notification({ type: 'DAILY_PLAN' }))).toBe(false)
  })

  it('提醒文案拼接标题与正文，重复时不重复念', () => {
    expect(reminderSpeechText(notification({ title: '任务将截止', content: '还有 1 小时' }))).toBe(
      '任务将截止。还有 1 小时',
    )
    expect(reminderSpeechText(notification({ title: '任务将截止', content: '任务将截止' }))).toBe(
      '任务将截止',
    )
  })
})

describe('自动朗读条件', () => {
  it('语音开 + 自动朗读开 + 支持 + 页面可见 + 空闲时才允许', () => {
    expect(shouldAutoReadAnswer(SETTINGS, ENV)).toBe(true)
    expect(shouldAutoReadAnswer({ ...SETTINGS, autoRead: false }, ENV)).toBe(false)
    expect(shouldAutoReadAnswer({ ...SETTINGS, voiceEnabled: false }, ENV)).toBe(false)
    expect(shouldAutoReadAnswer(SETTINGS, { ...ENV, supported: false })).toBe(false)
    expect(shouldAutoReadAnswer(SETTINGS, { ...ENV, pageVisible: false })).toBe(false)
    expect(shouldAutoReadAnswer(SETTINGS, { ...ENV, speechState: 'speaking' })).toBe(false)
  })

  it('提醒自动朗读同时受配置表与设置约束', () => {
    expect(shouldAutoSpeakReminder(notification({ type: 'TASK_DUE' }), SETTINGS, ENV)).toBe(true)
    expect(shouldAutoSpeakReminder(notification({ type: 'DAILY_PLAN' }), SETTINGS, ENV)).toBe(false)
    expect(
      shouldAutoSpeakReminder(notification({ type: 'TASK_DUE' }), { ...SETTINGS, autoRead: false }, ENV),
    ).toBe(false)
  })
})

describe('全局朗读状态', () => {
  it('同一时间只标记一条消息为正在朗读', () => {
    markReading('m1')
    expect(isReading('m1')).toBe(true)
    expect(isReading('m2')).toBe(false)
    markReading(null)
    expect(isReading('m1')).toBe(false)
  })
})
