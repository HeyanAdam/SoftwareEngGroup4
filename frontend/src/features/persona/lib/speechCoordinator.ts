import { usePersonaStore } from '../../../app/stores/persona'
import type { ChatViewMessage } from '../../chat/types'
import type { UserNotification } from '../../notification/types'
import { emitMouthPulse } from './mouthBus'
import { isReading, markReading, readingLocalId } from './readingState'
import {
  isEditableTarget,
  REMINDER_COOLDOWN_MS,
  reminderSpeechText,
  shouldAutoReadAnswer,
  shouldAutoSpeakReminder,
  type SpeechEnvironment,
} from './speechPolicy'
import { isSpeechSynthesisSupported, speakText, stopSpeaking } from './speech'

let lastReminderSpokenAt = 0
const attemptedReminderIds = new Set<number>()
const attemptedAnswerIds = new Set<string>()

function environment(now = Date.now()): SpeechEnvironment {
  const active = typeof document !== 'undefined' ? document.activeElement : null
  const store = usePersonaStore()
  return {
    supported: isSpeechSynthesisSupported(),
    pageVisible: typeof document === 'undefined' || document.visibilityState === 'visible',
    inputFocused: isEditableTarget(active),
    draftHasText: false,
    speechState: store.speechState,
    manualReading: readingLocalId.value !== null,
    now,
    lastReminderSpokenAt,
  }
}

function beginReading(token: string, text: string): boolean {
  const store = usePersonaStore()
  stopSpeaking()
  markReading(token)
  speakText(text, {
    rate: store.settings?.speechRate ?? 0.95,
    onStart: () => store.setSpeechState('speaking'),
    onBoundary: emitMouthPulse,
    onEnd: () => {
      if (readingLocalId.value === token) markReading(null)
      store.setSpeechState('idle')
    },
    onError: () => {
      if (readingLocalId.value === token) markReading(null)
      store.setSpeechState('idle')
    },
  })
  return true
}

export function assistantSpeechToken(message: ChatViewMessage): string {
  return message.localId
}

export function reminderSpeechToken(notification: UserNotification): string {
  return `reminder:${notification.id}`
}

export function toggleAssistantSpeech(message: ChatViewMessage): void {
  const token = assistantSpeechToken(message)
  if (isReading(token)) {
    stopCurrentSpeech()
    return
  }
  if (message.role !== 'assistant' || message.status !== 'completed' || !message.content.trim()) return
  beginReading(token, message.content)
}

export function maybeAutoReadAssistant(message: ChatViewMessage, draftHasText: boolean): boolean {
  const store = usePersonaStore()
  const token = assistantSpeechToken(message)
  if (attemptedAnswerIds.has(token)) return false
  attemptedAnswerIds.add(token)
  const env = { ...environment(), draftHasText }
  if (!shouldAutoReadAnswer(store.settings, env)) return false
  return beginReading(token, message.content)
}

export function maybeAutoSpeakReminder(notification: UserNotification): boolean {
  const store = usePersonaStore()
  if (attemptedReminderIds.has(notification.id)) return false
  attemptedReminderIds.add(notification.id)
  const now = Date.now()
  const env = environment(now)
  if (!shouldAutoSpeakReminder(notification, store.settings, env)) return false
  lastReminderSpokenAt = now
  return beginReading(reminderSpeechToken(notification), reminderSpeechText(notification))
}

export function stopSpeechIfToken(token: string): void {
  if (readingLocalId.value !== token) return
  stopCurrentSpeech()
}

export function stopCurrentSpeech(): void {
  const store = usePersonaStore()
  stopSpeaking()
  markReading(null)
  store.setSpeechState('idle')
}

export function resetSpeechCoordinator(): void {
  stopCurrentSpeech()
  lastReminderSpokenAt = 0
  attemptedReminderIds.clear()
  attemptedAnswerIds.clear()
}

export { REMINDER_COOLDOWN_MS }
