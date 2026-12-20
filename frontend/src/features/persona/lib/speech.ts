/**
 * 数字人语音能力（唯一入口）
 *
 * 【精读】所属任务：AI 数字人（前端语音/朗读协调）。
 * 【精读】文件定位：浏览器 speechSynthesis 的唯一封装 + 全局单读状态 + 提醒朗读策略表 + 自动朗读判定；组件不直接碰 speechSynthesis，也不自己写 onStart/onEnd 状态逻辑，统一调用 startSpeech。
 * 【精读】核心链路：maybeAutoReadAssistant / maybeAutoSpeakReminder → 去重（attemptedAnswerIds / attemptedReminderIds）→ autoSpeakAllowed 五条件 → startSpeech（唯一入口：先占 token 再取消上一段 → speakText；onStart/onEnd/onError 都先判断 readingLocalId 是否仍是本 token，再更新 speaking/idle）。
 * 【精读】关键常量：SPEECH_TEXT_LIMIT=1200 截断；PERSONA_REMINDER_CONFIG 只有 TASK_DUE/TASK_OVERDUE/EXAM_MILESTONE 自动朗读，DAILY_PLAN 虽会驱动桌宠但不朗读。
 * 【精读】易混：readingLocalId 是模块级 ref（跨消息实例只允许一条在念），值就是 token 本身（消息用 localId、提醒用 `reminder:{id}`、页面用固定前缀如 `persona:greeting`、`interview:question`）；手动朗读每次调用都重新占同一个 token 即可。
 * 【精读】边界：没有语音识别（SpeechRecognition 已删）；一次失败的朗读也会记入 attempted 集合，同一条不再重试；stripForSpeech 把代码块/公式替换成“已跳过”占位再念。
 *
 * 合并原 speech / speechCoordinator / speechPolicy / readingState 四个文件：
 * 1. TTS 封装：朗读前 cancel 上一段，避免两段声音重叠；
 * 2. 全局朗读状态：同一时间只允许一条消息或提醒在朗读；
 * 3. 自动朗读与提醒策略：一张配置表 + 最小判断条件；
 * 4. jsdom 没有 speechSynthesis，集中在这里才好写单测。
 *
 * 不包含语音识别：浏览器语音识别依赖外网与麦克风权限，答辩现场不可控，
 * 语音交互统一由 TTS 朗读体现。
 */

import { ref } from 'vue'
import { usePersonaStore } from '../../../app/stores/persona'
import type { ChatViewMessage } from '../../chat/types'
import type { UserNotification } from '../../notification/types'
import type { PersonaSettings, PersonaSpeechState } from '../types'

/** 单次朗读上限，超出截断（超长内容念十分钟没有意义） */
export const SPEECH_TEXT_LIMIT = 1200

interface SpeakOptions {
  rate: number
  lang?: string
  onStart?: () => void
  onEnd?: () => void
  onError?: (message: string) => void
}

export interface SpeechStartOptions {
  /** 不传则读 personaStore.settings.speechRate，仍缺省为 0.95 */
  rate?: number
  onStart?: () => void
  onEnd?: () => void
  onError?: (message: string) => void
}

export function isSpeechSynthesisSupported(): boolean {
  return typeof window !== 'undefined' && 'speechSynthesis' in window && 'SpeechSynthesisUtterance' in window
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

function pickChineseVoice(): SpeechSynthesisVoice | null {
  const voices = window.speechSynthesis.getVoices()
  if (!voices.length) return null
  return voices.find((voice) => voice.lang?.toLowerCase().startsWith('zh-cn'))
    ?? voices.find((voice) => voice.lang?.toLowerCase().startsWith('zh'))
    ?? null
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
  const voice = pickChineseVoice()
  if (voice) utterance.voice = voice

  utterance.onstart = () => options.onStart?.()
  utterance.onend = () => options.onEnd?.()
  utterance.onerror = () => options.onEnd?.()

  window.speechSynthesis.speak(utterance)
}

/* ══════════════════════════════════════════════════════════════
 * 全局朗读状态：放在模块里而不是组件里，保证跨消息实例同一时间只读一条
 * ══════════════════════════════════════════════════════════════ */

export const readingLocalId = ref<string | null>(null)

export function isReading(localId: string): boolean {
  return readingLocalId.value === localId
}

export function markReading(localId: string | null): void {
  readingLocalId.value = localId
}

// [精读] 全站朗读唯一入口（手动朗读 / 自动朗读 / 问候 / 复试念题共用）：先占 token 再取消上一段。只用 token 不够——同一段内容重读时 token 相同，所以再加 invocation 序号 generation：旧朗读被 cancel 后触发的 onend/onerror 因为 generation 已过期会被忽略，不会把新朗读的状态误打回 idle。
let speechGeneration = 0

export function startSpeech(token: string, text: string, options: SpeechStartOptions = {}): void {
  const store = usePersonaStore()
  const generation = ++speechGeneration
  const isCurrent = () => generation === speechGeneration && readingLocalId.value === token
  markReading(token)
  stopSpeaking()
  speakText(text, {
    rate: options.rate ?? store.settings?.speechRate ?? 0.95,
    onStart: () => {
      if (!isCurrent()) return
      store.setSpeechState('speaking')
      options.onStart?.()
    },
    onEnd: () => {
      if (isCurrent()) {
        markReading(null)
        store.setSpeechState('idle')
      }
      options.onEnd?.()
    },
    onError: (message) => {
      if (isCurrent()) {
        markReading(null)
        store.setSpeechState('idle')
      }
      options.onError?.(message)
    },
  })
}

/* ══════════════════════════════════════════════════════════════
 * 提醒配置表：类型 → 是否驱动桌宠、是否自动朗读（单一来源）
 * ══════════════════════════════════════════════════════════════ */

export interface PersonaReminderRule {
  speak: boolean
}

export const PERSONA_REMINDER_CONFIG: Partial<Record<UserNotification['type'], PersonaReminderRule>> = {
  TASK_DUE: { speak: true },
  TASK_OVERDUE: { speak: true },
  DAILY_PLAN: { speak: false },
  EXAM_MILESTONE: { speak: true },
}

export function isPersonaReminder(
  notification: UserNotification | null | undefined,
): notification is UserNotification {
  return Boolean(notification && PERSONA_REMINDER_CONFIG[notification.type])
}

export function shouldSpeakReminder(notification: UserNotification): boolean {
  return PERSONA_REMINDER_CONFIG[notification.type]?.speak ?? false
}

export function reminderSpeechText(notification: UserNotification): string {
  const title = notification.title.trim()
  const content = notification.content.trim()
  if (!title) return content
  if (!content || content === title) return title
  return `${title}。${content}`
}

/* ══════════════════════════════════════════════════════════════
 * 自动朗读条件：语音开 + 自动朗读开 + 浏览器支持 + 页面可见 + 数字人空闲
 * ══════════════════════════════════════════════════════════════ */

export interface AutoSpeakEnv {
  supported: boolean
  pageVisible: boolean
  speechState: PersonaSpeechState
}

function autoSpeakAllowed(settings: PersonaSettings | null, env: AutoSpeakEnv): boolean {
  return Boolean(
    settings?.voiceEnabled
    && settings.autoRead
    && env.supported
    && env.pageVisible
    && env.speechState === 'idle',
  )
}

export function shouldAutoReadAnswer(settings: PersonaSettings | null, env: AutoSpeakEnv): boolean {
  return autoSpeakAllowed(settings, env)
}

export function shouldAutoSpeakReminder(
  notification: UserNotification,
  settings: PersonaSettings | null,
  env: AutoSpeakEnv,
): boolean {
  return shouldSpeakReminder(notification) && autoSpeakAllowed(settings, env)
}

/* ══════════════════════════════════════════════════════════════
 * 朗读协调：AI 回答 / 提醒 / 手动朗读共用同一条状态机
 * ══════════════════════════════════════════════════════════════ */

const attemptedReminderIds = new Set<number>()
const attemptedAnswerIds = new Set<string>()

function currentEnv(): AutoSpeakEnv {
  return {
    supported: isSpeechSynthesisSupported(),
    pageVisible: typeof document === 'undefined' || document.visibilityState === 'visible',
    speechState: usePersonaStore().speechState,
  }
}

export function assistantSpeechToken(message: ChatViewMessage): string {
  return message.localId
}

export function reminderSpeechToken(notification: UserNotification): string {
  return `reminder:${notification.id}`
}

// [精读] 先记入 attempted 再判断是否满足条件：一条回答/提醒只尝试一次，之后无论成功失败、设置改不改都不会再自动念，防止重渲染或轮询导致重复出声。
export function maybeAutoReadAssistant(message: ChatViewMessage): boolean {
  const store = usePersonaStore()
  const token = assistantSpeechToken(message)
  if (attemptedAnswerIds.has(token)) return false
  attemptedAnswerIds.add(token)
  if (!shouldAutoReadAnswer(store.settings, currentEnv())) return false
  startSpeech(token, message.content)
  return true
}

// [精读] 提醒自动朗读同理：先按 notification.id 去重，再用 PERSONA_REMINDER_CONFIG 查该类型是否允许 speak，最后才过五条件。
export function maybeAutoSpeakReminder(notification: UserNotification): boolean {
  const store = usePersonaStore()
  if (attemptedReminderIds.has(notification.id)) return false
  attemptedReminderIds.add(notification.id)
  if (!shouldAutoSpeakReminder(notification, store.settings, currentEnv())) return false
  startSpeech(reminderSpeechToken(notification), reminderSpeechText(notification))
  return true
}

export function stopSpeechIfToken(token: string): void {
  if (readingLocalId.value !== token) return
  stopCurrentSpeech()
}

export function stopCurrentSpeech(): void {
  const store = usePersonaStore()
  speechGeneration += 1
  stopSpeaking()
  markReading(null)
  store.setSpeechState('idle')
}

export function resetSpeechCoordinator(): void {
  stopCurrentSpeech()
  attemptedReminderIds.clear()
  attemptedAnswerIds.clear()
}
