<template>
  <div
    class="persona-pet"
    :class="{
      'persona-pet--dragging': dragging,
      'persona-pet--mobile': isMobile,
    }"
    :style="rootStyle"
    data-persona-pet
  >
    <div
      v-if="activeReminder && !panelOpen"
      class="persona-pet__reminder"
      role="status"
      aria-live="polite"
    >
      <button type="button" class="persona-pet__reminder-main" @click="openReminder">
        <span class="persona-pet__reminder-title">{{ activeReminder.title }}</span>
        <span class="persona-pet__reminder-content">{{ activeReminder.content }}</span>
      </button>
      <button
        type="button"
        class="persona-pet__reminder-close"
        aria-label="关闭提醒"
        @click="dismissActiveReminder"
      >
        ×
      </button>
    </div>

    <div v-if="panelOpen" class="persona-pet__panel" role="dialog" aria-label="AI 伴学快捷面板">
      <header class="persona-pet__panel-head">
        <span class="persona-pet__mode" :style="{ '--pet-color': meta.color }">{{ meta.name }}</span>
        <el-button link size="small" @click="closePanel">收起</el-button>
      </header>

      <button
        v-if="activeReminder"
        type="button"
        class="persona-pet__panel-reminder"
        @click="openReminder"
      >
        <strong>{{ activeReminder.title }}</strong>
        <span>{{ activeReminder.content }}</span>
      </button>

      <p class="persona-pet__greeting">{{ greeting || meta.fallbackGreeting }}</p>

      <div class="persona-pet__stats">
        <span>今日 {{ completedCount }}/{{ todayCount }}</span>
        <span :class="{ 'persona-pet__overdue': hasOverdue }">逾期 {{ overdueCount }}</span>
      </div>

      <div class="persona-pet__quick">
        <button
          v-for="prompt in QUICK_PROMPTS.slice(0, 3)"
          :key="prompt"
          type="button"
          class="persona-pet__quick-item"
          @click="handleQuickPrompt(prompt)"
        >
          {{ prompt }}
        </button>
      </div>

      <div class="persona-pet__actions">
        <el-button size="small" type="primary" plain @click="goCheckin">去打卡</el-button>
        <el-button size="small" @click="goPersona">进入 AI 伴学</el-button>
      </div>

      <div class="persona-pet__foot">
        <el-button link size="small" @click="resetPosition">复位</el-button>
        <el-button link size="small" @click="hidePet">暂时隐藏</el-button>
      </div>
    </div>

    <button
      ref="handleRef"
      type="button"
      class="persona-pet__handle"
      :aria-label="`AI 伴学数字人，${meta.name}，${SPEECH_STATE_LABEL[state]}`"
      @pointerdown="onPointerDown"
    >
      <DigitalAvatar :mode="mode" :state="state" size="sm" />
      <span v-if="hasOverdue" class="persona-pet__dot" aria-hidden="true"></span>
    </button>
  </div>
</template>

<script setup lang="ts">
// [精读] 所属任务：AI 数字人（全局悬浮桌宠）。
// [精读] 文件定位：挂在 MainLayout 的常驻组件；只做四件事：拖拽定位 + 点击开快捷面板 + 展示主动提醒气泡 + 跳转 /persona、/chat。
// [精读] 核心链路：onPointerDown 记起点 → onPointerMove 位移 ≥5px 才判定拖动（夹在安全区 clampPoint）→ onPointerUp 若发生过拖动则设 300ms 点击抑制，否则 togglePanel；坐标存 localStorage(kaoyan.persona.pet.position.v1)，不进 Pinia。
// [精读] 提醒链路：activeReminder 来自 personaStore；watch(..., { immediate: true }) 到新 id 统一走 scheduleReminderDismiss 起 15s 定时器自动 dismiss（挂载前已有提醒也走同一入口），点气泡 openReminder 会先 markRead 再按 isSafeActionPath 跳转，关闭时用 reminderSpeechToken 停掉正在念的那条。
// [精读] 易混：复位/收起由 MainLayout 通过 defineExpose({ resetPosition, closePanel }) 调用；“暂时隐藏”写 personaStore.setPetHidden(true)（localStorage 持久化，不是本组件状态）。
// [精读] 边界：自动巡游、边界避让已删除，简化后只固定在右下角起手；指针拖拽用 setPointerCapture，组件卸载 onBeforeUnmount 会移除 window/document 监听并把 userSelect 还原。
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import DigitalAvatar from './DigitalAvatar.vue'
import { getModeMeta, QUICK_PROMPTS, SPEECH_STATE_LABEL } from '../lib/persona.copy'
import { PERSONA_PET_POSITION_KEY } from '../types'
import { usePersonaStore } from '../../../app/stores/persona'
import { useNotificationStore } from '../../../app/stores/notification'
import { isSafeActionPath } from '../../notification/realtime/notificationRealtime'
import { reminderSpeechToken, stopSpeechIfToken } from '../lib/speech'

/**
 * 全局悬浮桌宠
 *
 * 简化后只保留核心交互：固定角落 + 可拖拽 + 点击展开快捷面板 + 主动提醒气泡。
 * 去掉自动巡游与边界避让，坐标仍存 localStorage，窗口变化时夹回安全区。
 */
const PET_SIZE_DESKTOP = 84
const PET_SIZE_MOBILE = 56
const PET_PAGE_MARGIN = 20
const PET_HEADER_HEIGHT = 64
const PET_SIDEBAR_WIDTH = 220
const PET_DRAG_THRESHOLD = 5

interface PetPoint {
  x: number
  y: number
}

const router = useRouter()
const personaStore = usePersonaStore()
const notificationStore = useNotificationStore()

const handleRef = ref<HTMLButtonElement | null>(null)
const panelOpen = ref(false)
const isMobile = ref(typeof window !== 'undefined' ? window.innerWidth <= 768 : false)

const position = ref<PetPoint>({ x: 0, y: 0 })
const dragging = ref(false)

const mode = computed(() => personaStore.mode)
const meta = computed(() => getModeMeta(mode.value))
const state = computed(() => personaStore.speechState)
const greeting = computed(() => personaStore.greeting)
const activeReminder = computed(() => personaStore.activeReminder)
const hasOverdue = computed(() => personaStore.hasOverdue)
const overdueCount = computed(() => personaStore.overview?.overdueTaskCount ?? 0)
const todayCount = computed(() => personaStore.overview?.todayTaskCount ?? 0)
const completedCount = computed(() => personaStore.overview?.completedTaskCount ?? 0)

const petSize = computed(() => (isMobile.value ? PET_SIZE_MOBILE : PET_SIZE_DESKTOP))
const rootStyle = computed(() => ({
  '--pet-x': `${position.value.x}px`,
  '--pet-y': `${position.value.y}px`,
  '--pet-size': `${petSize.value}px`,
}))

/* ── 位置：固定右下角，可拖拽，始终夹在安全区内 ── */
function clampPoint(point: PetPoint): PetPoint {
  const size = petSize.value
  const minX = (isMobile.value ? 0 : PET_SIDEBAR_WIDTH) + PET_PAGE_MARGIN
  const minY = PET_HEADER_HEIGHT + PET_PAGE_MARGIN
  const maxX = window.innerWidth - size - PET_PAGE_MARGIN
  const maxY = window.innerHeight - size - PET_PAGE_MARGIN
  if (maxX < minX || maxY < minY) {
    return { x: Math.max(0, minX), y: Math.max(0, minY) }
  }
  return {
    x: Math.min(maxX, Math.max(minX, point.x)),
    y: Math.min(maxY, Math.max(minY, point.y)),
  }
}

function defaultPosition(): PetPoint {
  return clampPoint({
    x: window.innerWidth - petSize.value - PET_PAGE_MARGIN,
    y: window.innerHeight - petSize.value - PET_PAGE_MARGIN,
  })
}

function savePosition(): void {
  try {
    localStorage.setItem(
      PERSONA_PET_POSITION_KEY,
      JSON.stringify({
        x: Math.round(position.value.x),
        y: Math.round(position.value.y),
        viewportWidth: window.innerWidth,
        viewportHeight: window.innerHeight,
      }),
    )
  } catch {
    // 存不下不影响使用
  }
}

function restore(): void {
  let saved: { x: number; y: number } | null = null
  try {
    const raw = localStorage.getItem(PERSONA_PET_POSITION_KEY)
    saved = raw ? JSON.parse(raw) : null
  } catch {
    saved = null
  }
  if (saved && Number.isFinite(saved.x) && Number.isFinite(saved.y)) {
    position.value = clampPoint({ x: saved.x, y: saved.y })
  } else {
    position.value = defaultPosition()
  }
}

function applyClamp(): void {
  position.value = clampPoint(position.value)
  savePosition()
}

function resetPosition(): void {
  position.value = defaultPosition()
  savePosition()
}

/* ── 拖动与点击 ── */
let dragStart: { x: number; y: number; origin: PetPoint; pointerId: number } | null = null
let moved = false
let suppressClickUntil = 0

function onPointerDown(event: PointerEvent): void {
  if (event.button !== 0) return
  dragStart = {
    x: event.clientX,
    y: event.clientY,
    origin: { ...position.value },
    pointerId: event.pointerId,
  }
  moved = false
  handleRef.value?.setPointerCapture(event.pointerId)
  window.addEventListener('pointermove', onPointerMove)
  window.addEventListener('pointerup', onPointerUp)
  window.addEventListener('pointercancel', onPointerUp)
  document.body.style.userSelect = 'none'
}

function onPointerMove(event: PointerEvent): void {
  if (!dragStart) return
  const dx = event.clientX - dragStart.x
  const dy = event.clientY - dragStart.y
  if (!moved && Math.hypot(dx, dy) < PET_DRAG_THRESHOLD) return
  moved = true
  dragging.value = true
  position.value = clampPoint({
    x: dragStart.origin.x + dx,
    y: dragStart.origin.y + dy,
  })
}

function onPointerUp(): void {
  if (!dragStart) return
  const pointerId = dragStart.pointerId
  dragStart = null
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  window.removeEventListener('pointercancel', onPointerUp)
  document.body.style.userSelect = ''
  try {
    handleRef.value?.releasePointerCapture(pointerId)
  } catch {
    // 指针已释放
  }

  if (moved) {
    // 拖动结束后 300ms 内忽略点击，防止松手误展开
    suppressClickUntil = Date.now() + 300
    dragging.value = false
    savePosition()
    return
  }

  dragging.value = false
  togglePanel()
}

function togglePanel(): void {
  if (Date.now() < suppressClickUntil) return
  panelOpen.value = !panelOpen.value
}

function closePanel(): void {
  panelOpen.value = false
}

/* ── 导航 ── */
function goPersona(): void {
  panelOpen.value = false
  void router.push('/persona')
}

function goCheckin(): void {
  panelOpen.value = false
  void router.push({ path: '/persona', query: { checkin: '1' } })
}

function handleQuickPrompt(prompt: string): void {
  personaStore.openChatWithPrompt(prompt)
  panelOpen.value = false
  void router.push('/chat')
}

function hidePet(): void {
  panelOpen.value = false
  personaStore.setPetHidden(true)
}

/* ── 主动提醒气泡：默认停留 15 秒 ── */
const REMINDER_VISIBLE_MS = 15_000
let reminderTimer: number | null = null

function clearReminderTimer(): void {
  if (reminderTimer !== null) {
    window.clearTimeout(reminderTimer)
    reminderTimer = null
  }
}

// [精读] 15s 自动消失定时器唯一入口：先清旧定时器再按新 id 重挂，同一条提醒只保留一个定时器；id 为 null 表示当前没有提醒，只清理不复位。
function scheduleReminderDismiss(id: number | null): void {
  clearReminderTimer()
  if (id === null) return
  reminderTimer = window.setTimeout(() => {
    reminderTimer = null
    personaStore.dismissReminder(id)
  }, REMINDER_VISIBLE_MS)
}

function dismissActiveReminder(): void {
  const reminder = activeReminder.value
  if (!reminder) return
  stopSpeechIfToken(reminderSpeechToken(reminder))
  personaStore.dismissReminder(reminder.id)
  clearReminderTimer()
}

function openReminder(): void {
  const reminder = activeReminder.value
  if (!reminder) return
  void notificationStore.markRead(reminder.id)
  const target = reminder.actionPath
  dismissActiveReminder()
  if (isSafeActionPath(target)) void router.push(target)
}

// immediate 覆盖“挂载前 Store 里已有提醒”的情况，与实时到达的提醒共用同一个入口和时长
watch(
  () => activeReminder.value?.id ?? null,
  (id) => scheduleReminderDismiss(id),
  { immediate: true },
)

/* ── 生命周期 ── */
function handleResize(): void {
  isMobile.value = window.innerWidth <= 768
  applyClamp()
}

function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && panelOpen.value) closePanel()
}

onMounted(() => {
  restore()
  void personaStore.loadOverview()

  window.addEventListener('resize', handleResize)
  window.addEventListener('orientationchange', handleResize)
  document.addEventListener('keydown', handleKeydown)
})

onBeforeUnmount(() => {
  clearReminderTimer()
  const reminder = activeReminder.value
  if (reminder) {
    stopSpeechIfToken(reminderSpeechToken(reminder))
    personaStore.dismissReminder(reminder.id)
  }
  window.removeEventListener('resize', handleResize)
  window.removeEventListener('orientationchange', handleResize)
  document.removeEventListener('keydown', handleKeydown)
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  window.removeEventListener('pointercancel', onPointerUp)
  document.body.style.userSelect = ''
})

defineExpose({ resetPosition, closePanel })
</script>

<style scoped>
.persona-pet {
  position: fixed;
  left: 0;
  top: 0;
  z-index: 1800;
  width: var(--pet-size);
  height: var(--pet-size);
  transform: translate3d(var(--pet-x), var(--pet-y), 0);
}

.persona-pet--dragging {
  transition: none;
  cursor: grabbing;
}

.persona-pet__handle {
  position: relative;
  display: grid;
  place-items: center;
  width: 100%;
  height: 100%;
  padding: 0;
  border: none;
  border-radius: 50%;
  background: transparent;
  cursor: grab;
  touch-action: none;
}

.persona-pet__dot {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  border: 2px solid #fff;
  background: var(--el-color-danger);
}

.persona-pet__reminder {
  position: absolute;
  right: 0;
  bottom: calc(100% + 10px);
  display: flex;
  width: 270px;
  max-width: min(270px, calc(100vw - 32px));
  align-items: flex-start;
  gap: 4px;
  padding: 8px;
  border: 1px solid var(--el-color-warning-light-5);
  border-radius: 12px;
  background: #fffaf0;
  box-shadow: var(--el-box-shadow-light);
}

.persona-pet__reminder-main {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 3px;
  padding: 2px 4px;
  border: 0;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.persona-pet__reminder-title {
  font-size: 12px;
  font-weight: 700;
  color: var(--el-color-warning-dark-2);
}

.persona-pet__reminder-content {
  display: -webkit-box;
  overflow: hidden;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-regular);
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.persona-pet__reminder-close {
  flex: none;
  width: 22px;
  height: 22px;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: transparent;
  color: var(--el-text-color-secondary);
  font-size: 16px;
  line-height: 22px;
  cursor: pointer;
}

.persona-pet__reminder-close:hover {
  background: var(--el-fill-color);
  color: var(--el-text-color-primary);
}

.persona-pet__panel {
  position: absolute;
  right: 0;
  bottom: calc(100% + 10px);
  width: 300px;
  max-width: min(320px, calc(100vw - 32px));
  padding: 12px;
  border-radius: 12px;
  border: 1px solid var(--el-border-color-light);
  background: #fff;
  box-shadow: var(--el-box-shadow-light);
}

.persona-pet__panel-reminder {
  display: flex;
  width: 100%;
  flex-direction: column;
  gap: 3px;
  margin-top: 8px;
  padding: 8px 10px;
  border: 1px solid var(--el-color-warning-light-5);
  border-radius: 8px;
  background: #fffaf0;
  color: var(--el-text-color-regular);
  font-size: 12px;
  line-height: 1.5;
  text-align: left;
  cursor: pointer;
}

.persona-pet__panel-reminder strong {
  color: var(--el-color-warning-dark-2);
}

.persona-pet__panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.persona-pet__mode {
  padding: 1px 8px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--pet-color) 16%, #fff);
  color: var(--pet-color);
  font-size: 12px;
}

.persona-pet__greeting {
  margin: 8px 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--el-text-color-regular);
}

.persona-pet__stats {
  display: flex;
  gap: 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.persona-pet__overdue {
  color: var(--el-color-danger);
}

.persona-pet__quick {
  display: grid;
  gap: 6px;
  margin: 10px 0;
}

.persona-pet__quick-item {
  padding: 6px 10px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
  font-size: 12px;
  text-align: left;
  cursor: pointer;
}

.persona-pet__quick-item:hover {
  border-color: var(--el-color-primary-light-5);
  color: var(--el-color-primary);
}

.persona-pet__actions {
  display: flex;
  gap: 8px;
}

.persona-pet__foot {
  display: flex;
  justify-content: space-between;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--el-border-color-light);
}

.persona-pet--mobile .persona-pet__panel {
  width: 260px;
}
</style>
