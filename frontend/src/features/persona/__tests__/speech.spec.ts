// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  createRecognizer,
  isSpeechRecognitionSupported,
  isSpeechSynthesisSupported,
  pickYouthChineseVoice,
  speakText,
  SPEECH_TEXT_LIMIT,
  stopSpeaking,
  stripForSpeech,
  YOUTH_SPEECH_PITCH,
} from '../lib/speech'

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

  it('不支持识别时返回 false，且 start 安全返回 false', () => {
    expect(isSpeechRecognitionSupported()).toBe(false)
    const recognizer = createRecognizer({})
    expect(recognizer.supported).toBe(false)
    expect(recognizer.start()).toBe(false)
    expect(() => recognizer.stop()).not.toThrow()
    expect(recognizer.isRunning()).toBe(false)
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

  function stubSynthesis(voices: Partial<SpeechSynthesisVoice>[] = []) {
    const cancel = vi.fn()
    const speak = vi.fn()
    vi.stubGlobal('speechSynthesis', { cancel, speak, getVoices: () => voices })
    class FakeUtterance {
      text: string
      lang = ''
      rate = 1
      pitch = 1
      voice: unknown = null
      onstart: (() => void) | null = null
      onend: (() => void) | null = null
      onerror: (() => void) | null = null
      onboundary: (() => void) | null = null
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

  it('优先选择青春自然中文声线并设置青春音高', () => {
    const voices = [
      { name: 'Microsoft Huihui - Chinese', lang: 'zh-CN', localService: true },
      { name: 'Microsoft Yunxi Online (Natural) - Chinese', lang: 'zh-CN', localService: false },
      { name: 'Microsoft Xiaoxiao Online (Natural) - Chinese', lang: 'zh-CN', localService: false },
    ] as SpeechSynthesisVoice[]
    expect(pickYouthChineseVoice(voices)?.name).toContain('Xiaoxiao')
    const { speak } = stubSynthesis(voices)
    speakText('你好，我是你的考研学习搭子', { rate: 0.95 })
    const utterance = speak.mock.calls[0][0] as { pitch: number; voice?: { name: string } }
    expect(utterance.pitch).toBe(YOUTH_SPEECH_PITCH)
    expect(utterance.voice?.name).toContain('Xiaoxiao')
  })

  it('stopSpeaking 在没有 API 时不抛错', () => {
    vi.stubGlobal('speechSynthesis', undefined)
    expect(() => stopSpeaking()).not.toThrow()
  })
})
