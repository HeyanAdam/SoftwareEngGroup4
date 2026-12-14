/**
 * AI 伴学数字人 Store
 *
 * 几条硬规则（组件不再各自判断）：
 * 1. loadOverview 是页面进入时的唯一总数据请求，不额外再拉 settings；
 * 2. 设置保存成功后一律用接口返回值覆盖，不做「本地先改再等失败回滚」的假成功；
 * 3. 打卡成功后重新拉 overview，连签天数以服务端为准，不由前端 +1；
 * 4. 退出登录清空 overview 与 pendingChatPrompt；
 * 5. Store 不直接调用 speechSynthesis，语音归 lib/speech.ts 与组件管；
 * 6. 桌宠坐标不入 Store，只在 petMotion 与 localStorage 里。
 */

import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  checkinToday,
  fetchPersonaOverview,
  fetchRecentCheckins,
  savePersonaSettings,
} from '../../features/persona/api/persona.api'
import {
  PERSONA_PET_HIDDEN_KEY,
  type CheckinDay,
  type CheckinPayload,
  type CheckinResult,
  type PersonaMode,
  type PersonaOverview,
  type PersonaPetMotionState,
  type PersonaSettings,
  type PersonaSpeechState,
} from '../../features/persona/types'
import type { UserNotification } from '../../features/notification/types'
import { isPersonaReminder } from '../../features/persona/lib/speechPolicy'

function readPetHidden(): boolean {
  if (typeof localStorage === 'undefined') return false
  return localStorage.getItem(PERSONA_PET_HIDDEN_KEY) === '1'
}

export const usePersonaStore = defineStore('persona', () => {
  const overview = ref<PersonaOverview | null>(null)
  const checkins = ref<CheckinDay[]>([])
  const loading = ref(false)
  const savingSettings = ref(false)
  const checkingIn = ref(false)
  const errorMessage = ref('')
  const speechState = ref<PersonaSpeechState>('idle')
  const petMotionState = ref<PersonaPetMotionState>('idle')
  /** 从 AI 伴学跳到聊天时带过去的问题，不自动发送 */
  const pendingChatPrompt = ref('')
  const petHidden = ref(readPetHidden())
  /** 当前由实时通知触发、仍在桌宠上展示的提醒 */
  const activeReminder = ref<UserNotification | null>(null)
  const acceptedReminderIds = new Set<number>()
  /** 已加载过一次，避免每个组件挂载都重复请求 */
  const loaded = ref(false)

  const settings = computed<PersonaSettings | null>(() => overview.value?.settings ?? null)
  const mode = computed<PersonaMode>(() => overview.value?.settings.mode ?? 'gentle')
  const greeting = computed(() => overview.value?.greeting ?? '')
  const hasOverdue = computed(() => (overview.value?.overdueTaskCount ?? 0) > 0)
  const isEmptyTasks = computed(() => (overview.value?.todayTaskCount ?? 0) === 0)

  async function loadOverview(force = false): Promise<void> {
    if (loading.value) return
    if (loaded.value && !force) return
    loading.value = true
    errorMessage.value = ''
    try {
      overview.value = await fetchPersonaOverview()
      loaded.value = true
      // 打卡条带单独拉，失败不影响主数据
      checkins.value = await fetchRecentCheckins()
    } catch (error) {
      errorMessage.value = error instanceof Error ? error.message : '加载失败，请重试'
    } finally {
      loading.value = false
    }
  }

  /** 只更新设置：成功以服务端返回为准，失败抛出由组件提示并回滚 UI */
  async function saveSettings(patch: Partial<PersonaSettings>): Promise<PersonaSettings | null> {
    if (savingSettings.value) return null
    savingSettings.value = true
    errorMessage.value = ''
    try {
      const next = await savePersonaSettings(patch)
      if (overview.value) {
        overview.value = { ...overview.value, settings: { ...overview.value.settings, ...next } }
      }
      return next
    } catch (error) {
      errorMessage.value = error instanceof Error ? error.message : '设置保存失败'
      throw error
    } finally {
      savingSettings.value = false
    }
  }

  async function setMode(next: PersonaMode): Promise<boolean> {
    if (overview.value?.settings.mode === next) return true
    try {
      await saveSettings({ mode: next })
      return true
    } catch {
      return false
    }
  }

  async function checkin(payload: CheckinPayload): Promise<CheckinResult | null> {
    if (checkingIn.value) return null
    checkingIn.value = true
    errorMessage.value = ''
    try {
      const result = await checkinToday(payload)
      // 服务端才是连签天数的唯一来源
      await loadOverview(true)
      return result
    } catch (error) {
      errorMessage.value = error instanceof Error ? error.message : '打卡失败，请重试'
      throw error
    } finally {
      checkingIn.value = false
    }
  }

  function openChatWithPrompt(prompt: string): void {
    pendingChatPrompt.value = prompt
  }

  function consumePendingPrompt(): string {
    const prompt = pendingChatPrompt.value
    pendingChatPrompt.value = ''
    return prompt
  }

  function setSpeechState(state: PersonaSpeechState): void {
    speechState.value = state
  }

  function setPetMotionState(state: PersonaPetMotionState): void {
    petMotionState.value = state
  }

  function setPetHidden(hidden: boolean): void {
    petHidden.value = hidden
    if (typeof localStorage === 'undefined') return
    if (hidden) localStorage.setItem(PERSONA_PET_HIDDEN_KEY, '1')
    else localStorage.removeItem(PERSONA_PET_HIDDEN_KEY)
  }

  /** 只接受适合桌宠展示的实时通知；同一条通知只接收一次。 */
  function acceptReminder(notification: UserNotification | null | undefined): UserNotification | null {
    if (!isPersonaReminder(notification) || acceptedReminderIds.has(notification.id)) return null
    acceptedReminderIds.add(notification.id)
    activeReminder.value = notification
    return notification
  }

  function dismissReminder(id?: number): void {
    if (!activeReminder.value || (id !== undefined && activeReminder.value.id !== id)) return
    activeReminder.value = null
  }

  function reset(): void {
    overview.value = null
    checkins.value = []
    loading.value = false
    savingSettings.value = false
    checkingIn.value = false
    errorMessage.value = ''
    speechState.value = 'idle'
    petMotionState.value = 'idle'
    pendingChatPrompt.value = ''
    activeReminder.value = null
    acceptedReminderIds.clear()
    loaded.value = false
  }

  return {
    overview,
    checkins,
    loading,
    savingSettings,
    checkingIn,
    errorMessage,
    speechState,
    petMotionState,
    pendingChatPrompt,
    petHidden,
    activeReminder,
    loaded,
    settings,
    mode,
    greeting,
    hasOverdue,
    isEmptyTasks,
    loadOverview,
    saveSettings,
    setMode,
    checkin,
    openChatWithPrompt,
    consumePendingPrompt,
    setSpeechState,
    setPetMotionState,
    setPetHidden,
    acceptReminder,
    dismissReminder,
    reset,
  }
})
