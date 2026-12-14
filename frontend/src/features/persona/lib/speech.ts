/**
 * 浏览器语音能力封装（TTS + 语音识别）
 *
 * 组件里不直接碰 window.speechSynthesis / SpeechRecognition，原因有三：
 * 1. 朗读前必须 cancel 上一段，否则两段声音重叠；
 * 2. 识别结果有中间态，只有在这里才能保证「取消/拒绝后恢复原输入」；
 * 3. jsdom 没有这些 API，集中在一处才好写单测。
 *
 * 口型联动：TTS 的 onboundary（词边界）是唯一能拿到「说到第几个字」的信号，
 * Chrome/Edge 支持，Safari 不保证 —— 所以 onBoundary 是可选的，不传就只做朗读。
 */

/** 单次朗读上限，超出截断（超长内容念十分钟没有意义） */
export const SPEECH_TEXT_LIMIT = 1200
/** 青春学生声线的基础音高；用户语速仍由设置控制 */
export const YOUTH_SPEECH_PITCH = 1.14

/** 语音识别的最小类型声明（TS 标准库不含 SpeechRecognition） */
interface SpeechRecognitionAlternativeLike {
  transcript: string
}

interface SpeechRecognitionResultLike {
  readonly isFinal: boolean
  readonly length: number
  [index: number]: SpeechRecognitionAlternativeLike
}

interface SpeechRecognitionResultListLike {
  readonly length: number
  [index: number]: SpeechRecognitionResultLike
}

interface SpeechRecognitionEventLike {
  readonly resultIndex: number
  readonly results: SpeechRecognitionResultListLike
}

interface SpeechRecognitionErrorEventLike {
  readonly error: string
}

interface SpeechRecognitionLike {
  lang: string
  continuous: boolean
  interimResults: boolean
  start: () => void
  stop: () => void
  abort: () => void
  onresult: ((event: SpeechRecognitionEventLike) => void) | null
  onerror: ((event: SpeechRecognitionErrorEventLike) => void) | null
  onend: (() => void) | null
}

type SpeechRecognitionCtor = new () => SpeechRecognitionLike

interface SpeakOptions {
  rate: number
  pitch?: number
  lang?: string
  onStart?: () => void
  onEnd?: () => void
  onError?: (message: string) => void
  /** 词边界回调：用于驱动 Live2D 嘴型 */
  onBoundary?: () => void
}

export function isSpeechSynthesisSupported(): boolean {
  if (typeof window === 'undefined' || !('speechSynthesis' in window) || !('SpeechSynthesisUtterance' in window)) {
    return false
  }
  try {
    // 提前触发浏览器加载本地/在线声线列表，首次朗读就能选到更年轻的中文声音。
    window.speechSynthesis.getVoices()
  } catch {
    // 某些嵌入式 WebView 只提供最小接口，不影响后续 speak 兜底
  }
  return true
}

function getRecognitionCtor(): SpeechRecognitionCtor | null {
  if (typeof window === 'undefined') return null
  const scope = window as unknown as Record<string, unknown>
  const ctor = scope.SpeechRecognition ?? scope.webkitSpeechRecognition
  return typeof ctor === 'function' ? (ctor as SpeechRecognitionCtor) : null
}

export function isSpeechRecognitionSupported(): boolean {
  return getRecognitionCtor() !== null
}

/**
 * 朗读前清理 Markdown：代码块、公式、链接、标记符号都要去掉，
 * 否则会把「三个反引号」「美元符号」一起念出来。
 */
export function stripForSpeech(text: string): string {
  return text
    .replace(/```[\s\S]*?```/g, '（代码块已跳过）')
    .replace(/`([^`]*)`/g, '$1')
    .replace(/\$\$[\s\S]*?\$\$/g, '（公式已跳过）')
    .replace(/\$[^$\n]*\$/g, '（公式已跳过）')
    .replace(/!\[[^\]]*\]\([^)]*\)/g, '')
    .replace(/\[([^\]]*)\]\([^)]*\)/g, '$1')
    .replace(/^\s{0,3}#{1,6}\s*/gm, '')
    .replace(/^\s{0,3}>\s?/gm, '')
    .replace(/^\s*[-*+]\s+/gm, '')
    .replace(/\*\*([^*]*)\*\*/g, '$1')
    .replace(/\*([^*]*)\*/g, '$1')
    .replace(/~~([^~]*)~~/g, '$1')
    .replace(/\|/g, ' ')
    .replace(/\n{2,}/g, '\n')
    .replace(/[ \t]{2,}/g, ' ')
    .trim()
}

const YOUTH_VOICE_PRIORITY = [
  'xiaoxiao',
  'xiaoyi',
  'xiaomo',
  'xiaorui',
  'xiaohan',
  'xiaomeng',
  'yunxi',
  'yunyang',
  'yunye',
] as const

function voiceScore(voice: SpeechSynthesisVoice): number {
  const lang = voice.lang?.toLowerCase() ?? ''
  const name = voice.name?.toLowerCase() ?? ''
  if (!lang.startsWith('zh')) return -1
  let score = lang === 'zh-cn' || lang === 'zh_cn' ? 100 : 55
  if (/(natural|neural|online)/.test(name)) score += 42
  const priority = YOUTH_VOICE_PRIORITY.findIndex((keyword) => name.includes(keyword))
  if (priority >= 0) score += 60 - priority * 4
  if (voice.localService) score += 8
  return score
}

/**
 * 从浏览器可选声线里优先挑自然、年轻的中文声音。
 * 不同系统暴露的名称不同：Edge 常见 Xiaoxiao / Xiaoyi / Yunxi，Chrome/Android 可能只有通用 zh-CN；
 * 找不到优先名称时会稳定回落到得分最高的中文声线。
 */
export function pickYouthChineseVoice(
  voices: readonly SpeechSynthesisVoice[],
): SpeechSynthesisVoice | null {
  const candidates = voices
    .map((voice) => ({ voice, score: voiceScore(voice) }))
    .filter((item) => item.score >= 0)
    .sort((left, right) => right.score - left.score)
  return candidates[0]?.voice ?? null
}

function pickChineseVoice(): SpeechSynthesisVoice | null {
  return pickYouthChineseVoice(window.speechSynthesis.getVoices())
}

/** 浏览器原始错误码不直接弹给用户，统一转中文 */
function describeSpeechError(code: string): string {
  switch (code) {
    case 'not-allowed':
    case 'service-not-allowed':
      return '麦克风权限被拒绝，请在浏览器地址栏重新允许'
    case 'no-speech':
      return '没有听到声音，请再说一次'
    case 'audio-capture':
      return '没有检测到麦克风设备'
    case 'network':
      return '语音服务网络异常'
    case 'aborted':
      return ''
    default:
      return '语音识别失败，请重试'
  }
}

export function stopSpeaking(): void {
  if (!isSpeechSynthesisSupported()) return
  window.speechSynthesis.cancel()
}

/**
 * 朗读一段文本。
 * 不支持时静默返回，调用方通过 isSpeechSynthesisSupported 决定隐藏按钮。
 */
export function speakText(text: string, options: SpeakOptions): void {
  if (!isSpeechSynthesisSupported()) {
    options.onError?.('当前浏览器不支持语音朗读')
    return
  }
  const cleaned = stripForSpeech(text).slice(0, SPEECH_TEXT_LIMIT)
  if (!cleaned) {
    options.onError?.('这条消息没有可朗读的文字')
    return
  }

  // 先取消上一段，避免重叠
  window.speechSynthesis.cancel()

  const utterance = new SpeechSynthesisUtterance(cleaned)
  utterance.lang = options.lang ?? 'zh-CN'
  utterance.rate = options.rate
  utterance.pitch = options.pitch ?? YOUTH_SPEECH_PITCH
  const voice = pickChineseVoice()
  if (voice) utterance.voice = voice

  utterance.onstart = () => options.onStart?.()
  utterance.onend = () => options.onEnd?.()
  utterance.onerror = () => options.onEnd?.()
  if (options.onBoundary) {
    utterance.onboundary = () => options.onBoundary?.()
  }

  window.speechSynthesis.speak(utterance)
}

export interface RecognizerHandlers {
  /** 中间结果：实时填入输入框 */
  onInterim?: (text: string) => void
  /** 最终结果：保留在输入框，不自动发送 */
  onFinal?: (text: string) => void
  onError?: (message: string) => void
  onEnd?: () => void
}

export interface Recognizer {
  supported: boolean
  start: () => boolean
  stop: () => void
  abort: () => void
  isRunning: () => boolean
}

/**
 * 语音识别控制器。
 * - 用户拒绝权限只提示一次，不循环申请；
 * - stop 会保留已识别结果，abort 丢弃（用于取消场景）。
 */
export function createRecognizer(handlers: RecognizerHandlers): Recognizer {
  const Ctor = getRecognitionCtor()
  if (!Ctor) {
    return {
      supported: false,
      start: () => false,
      stop: () => {},
      abort: () => {},
      isRunning: () => false,
    }
  }

  let recognition: SpeechRecognitionLike | null = null
  let running = false
  let finalText = ''
  let aborted = false

  function ensure(): SpeechRecognitionLike {
    if (recognition) return recognition
    const instance = new (Ctor as SpeechRecognitionCtor)()
    instance.lang = 'zh-CN'
    instance.continuous = false
    instance.interimResults = true
    instance.onresult = (event) => {
      let interim = ''
      for (let index = event.resultIndex; index < event.results.length; index += 1) {
        const result = event.results[index]
        const transcript = result[0]?.transcript ?? ''
        if (result.isFinal) finalText += transcript
        else interim += transcript
      }
      handlers.onInterim?.(`${finalText}${interim}`)
    }
    instance.onerror = (event) => {
      const message = describeSpeechError(event.error)
      if (message) handlers.onError?.(message)
    }
    instance.onend = () => {
      running = false
      if (!aborted && finalText) handlers.onFinal?.(finalText)
      handlers.onEnd?.()
    }
    recognition = instance
    return instance
  }

  return {
    supported: true,
    start: () => {
      const instance = ensure()
      finalText = ''
      aborted = false
      try {
        instance.start()
        running = true
        return true
      } catch {
        // 已经在识别中会抛 InvalidStateError，直接视为失败不重复启动
        running = false
        return false
      }
    },
    stop: () => {
      if (!recognition || !running) return
      recognition.stop()
    },
    abort: () => {
      if (!recognition) return
      aborted = true
      finalText = ''
      recognition.abort()
      running = false
    },
    isRunning: () => running,
  }
}
