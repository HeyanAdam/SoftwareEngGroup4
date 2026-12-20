/**
 * AI 伴学数字人 Store
 *
 * 【精读】所属任务：AI 数字人（前端全局状态）。
 * 【精读】文件定位：overview 是唯一数据源，settings/mode/greeting/hasOverdue 都是它的 computed 派生；所有 persona 组件只读这里，不各自发请求。
 * 【精读】核心链路：loadOverview(force=false) 带 loaded 短路 + loading 互斥（页面挂载只拉一次，打卡/显式刷新才 force）；saveSettings 成功后用服务端返回值覆盖 overview.settings；checkin 成功后再 loadOverview(true) 重拉连签。
 * 【精读】易混：pendingChatPrompt 只是“从数字人跳到聊天时带过去的问题”，ChatPage 用 consumePendingPrompt 取走并清空，不自动发送；speechState 是给动画用的三态，Store 自己不调 speechSynthesis。
 * 【精读】边界：petHidden 持久化在 localStorage(kaoyan.persona.pet.hidden.v1)，桌宠坐标不进 Store；acceptReminder 用 acceptedReminderIds 保证同一条通知只弹一次，activeReminder 只是当前展示项。
 *
 * 几条硬规则（组件不再各自判断）：
 * 1. loadOverview 是页面进入时的唯一总数据请求，不额外再拉 settings；
 * 2. 设置保存成功后一律用接口返回值覆盖，不做「本地先改再等失败回滚」的假成功；
 * 3. 打卡成功后重新拉 overview，连签天数以服务端为准，不由前端 +1；
 * 4. 退出登录清空 overview 与 pendingChatPrompt；
 * 5. Store 不直接调用 speechSynthesis，语音归 lib/speech.ts 与组件管；
 * 6. 桌宠坐标不入 Store，只在 localStorage 里。
 */

import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  checkinToday,
  fetchPersonaOverview,
  savePersonaSettings,
} from '../../features/persona/api/persona.api'
import {
  PERSONA_PET_HIDDEN_KEY,
  type CheckinPayload,
  type CheckinResult,
  type PersonaMode,
  type PersonaOverview,
  type PersonaSettings,
  type PersonaSpeechState,
} from '../../features/persona/types'
import type { UserNotification } from '../../features/notification/types'
import { isPersonaReminder } from '../../features/persona/lib/speech'

function readPetHidden(): boolean {
  if (typeof localStorage === 'undefined') return false
  return localStorage.getItem(PERSONA_PET_HIDDEN_KEY) === '1'
}

export const usePersonaStore = defineStore('persona', () => {
  const overview = ref<PersonaOverview | null>(null)
  const loading = ref(false)
  const savingSettings = ref(false)
  const checkingIn = ref(false)
  const errorMessage = ref('')
  const speechState = ref<PersonaSpeechState>('idle')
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

  // [精读] 唯一总请求：loading 期间重入直接返回（避免并发），loaded 之后再调用不 force 也直接返回；force=true 只用于打卡后刷新和手动重试。
  async function loadOverview(force = false): Promise<void> {
    if (loading.value) return
    if (loaded.value && !force) return
    loading.value = true
    errorMessage.value = ''
    try {
      overview.value = await fetchPersonaOverview()
      loaded.value = true
    } catch (error) {
      errorMessage.value = error instanceof Error ? error.message : '加载失败，请重试'
    } finally {
      loading.value = false
    }
  }

  // [精读] 不做乐观更新：把 patch 交给后端，回来用返回值合并 settings；失败会 throw，由组件决定是否回滚表单，同时把错误写进 errorMessage。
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

  // [精读] 打卡 = 写入 + 重拉：先 PUT 今天（服务端 upsert），再 force 刷新 overview，前端不自己给连签 +1。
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

  function setPetHidden(hidden: boolean): void {
    petHidden.value = hidden
    if (typeof localStorage === 'undefined') return
    if (hidden) localStorage.setItem(PERSONA_PET_HIDDEN_KEY, '1')
    else localStorage.removeItem(PERSONA_PET_HIDDEN_KEY)
  }

  // [精读] 桌宠提醒入口：类型不在 PERSONA_REMINDER_CONFIG（isPersonaReminder 已过滤）或同 id 已接收过都返回 null；同一次登录会话内只接收一次，reset 才清空。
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

  // [精读] 退出登录调用：清空 overview/pendingChatPrompt/activeReminder 与去重集合，并复位 loaded，下次进入页面会重新拉取。
  function reset(): void {
    overview.value = null
    loading.value = false
    savingSettings.value = false
    checkingIn.value = false
    errorMessage.value = ''
    speechState.value = 'idle'
    pendingChatPrompt.value = ''
    activeReminder.value = null
    acceptedReminderIds.clear()
    loaded.value = false
  }

  return {
    overview,
    loading,
    savingSettings,
    checkingIn,
    errorMessage,
    speechState,
    pendingChatPrompt,
    petHidden,
    activeReminder,
    loaded,
    settings,
    mode,
    greeting,
    hasOverdue,
    loadOverview,
    saveSettings,
    setMode,
    checkin,
    openChatWithPrompt,
    consumePendingPrompt,
    setSpeechState,
    setPetHidden,
    acceptReminder,
    dismissReminder,
    reset,
  }
})
