<template>
  <div
    class="persona-pet"
    :class="{
      'persona-pet--dragging': motionState === 'dragging',
      'persona-pet--moving': motionState === 'moving',
      'persona-pet--mobile': isMobile,
    }"
    :style="rootStyle"
    data-persona-pet
  >
    <div v-if="panelOpen" class="persona-pet__panel" role="dialog" aria-label="AI 伴学快捷面板">
      <header class="persona-pet__panel-head">
        <span class="persona-pet__mode" :style="{ '--pet-color': meta.color }">{{ meta.name }}</span>
        <el-button link size="small" @click="closePanel">收起</el-button>
      </header>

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

      <div class="persona-pet__switch">
        <span class="persona-pet__switch-label">自动巡游</span>
        <el-switch
          :model-value="autoMoveEnabled"
          :loading="savingAutoMove"
          size="small"
          @update:model-value="handleToggleAutoMove"
        />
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
      <DigitalAvatar :mode="mode" :state="state" :avatar-key="avatarKey" size="sm" />
      <span v-if="hasOverdue" class="persona-pet__dot" aria-hidden="true"></span>
    </button>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import DigitalAvatar from './DigitalAvatar.vue'
import { getModeMeta, QUICK_PROMPTS, SPEECH_STATE_LABEL } from '../lib/persona.copy'
import {
  canAutoMove,
  chooseAutoTarget,
  clampPetPosition,
  defaultPetPosition,
  PET_HEADER_HEIGHT,
  PET_DRAG_THRESHOLD,
  PET_PAGE_MARGIN,
  PET_SIDEBAR_WIDTH,
  PET_SIZE_DESKTOP,
  PET_SIZE_MOBILE,
  restorePetPosition,
  type PetMotionContext,
  type PetPoint,
} from '../lib/petMotion'
import { PERSONA_PET_POSITION_KEY, type PersonaPetMotionState } from '../types'
import { usePersonaStore } from '../../../app/stores/persona'

/**
 * 全局悬浮桌宠
 *
 * 三个必须成立的约束：
 * 1. 只在 MainLayout 挂一次，路由切换不销毁（否则待机动作每次从头开始）；
 * 2. 坐标走 transform + CSS transition，不逐帧改 left/top；
 * 3. 自动巡游前要过 canAutoMove 的十条判断，任何一条不满足就停在原地，不排队。
 */
const router = useRouter()
const personaStore = usePersonaStore()

const handleRef = ref<HTMLButtonElement | null>(null)
const panelOpen = ref(false)
const isMobile = ref(typeof window !== 'undefined' ? window.innerWidth <= 768 : false)

const position = ref<PetPoint>({ x: 0, y: 0 })
const motionState = ref<PersonaPetMotionState>('idle')
const savingAutoMove = ref(false)

const mode = computed(() => personaStore.mode)
const meta = computed(() => getModeMeta(mode.value))
const state = computed(() => personaStore.speechState)
const greeting = computed(() => personaStore.greeting)
const avatarKey = computed(() => personaStore.settings?.avatarKey ?? 'avatar_01')
const hasOverdue = computed(() => personaStore.hasOverdue)
const overdueCount = computed(() => personaStore.overview?.overdueTaskCount ?? 0)
const todayCount = computed(() => personaStore.overview?.todayTaskCount ?? 0)
const completedCount = computed(() => personaStore.overview?.completedTaskCount ?? 0)
const autoMoveEnabled = computed(() => personaStore.settings?.autoMoveEnabled ?? true)

const petSize = computed(() => (isMobile.value ? PET_SIZE_MOBILE : PET_SIZE_DESKTOP))
const rootStyle = computed(() => ({
  '--pet-x': `${position.value.x}px`,
  '--pet-y': `${position.value.y}px`,
  '--pet-size': `${petSize.value}px`,
}))

/* ── 上下文组装：把 Store + DOM 测量结果拼成纯函数要的结构 ── */
let lastInteractionAt = Date.now()
let autoTimer: number | null = null
let hoverPaused = false
let overlayObserver: MutationObserver | null = null

function collectAvoidRects(): DOMRect[] {
  const nodes = document.querySelectorAll<HTMLElement>('[data-persona-avoid]')
  const rects: DOMRect[] = []
  nodes.forEach((node) => {
    const rect = node.getBoundingClientRect()
    if (rect.width > 0 && rect.height > 0) rects.push(rect)
  })
  return rects
}

function buildContext(): PetMotionContext {
  const size = petSize.value
  return {
    viewportWidth: window.innerWidth,
    viewportHeight: window.innerHeight,
    petWidth: size,
    petHeight: size,
    pageMargin: PET_PAGE_MARGIN,
    headerHeight: PET_HEADER_HEIGHT,
    sidebarWidth: isMobile.value ? 0 : PET_SIDEBAR_WIDTH,
    current: position.value,
    avoidRects: collectAvoidRects(),
    reducedMotion: window.matchMedia('(prefers-reduced-motion: reduce)').matches,
    pageVisible: document.visibilityState === 'visible',
    mobile: isMobile.value,
    autoMoveEnabled: autoMoveEnabled.value,
    expanded: panelOpen.value,
    busy: personaStore.speechState !== 'idle' || hoverPaused,
    recentlyActive: Date.now() - lastInteractionAt < 20_000,
  }
}

/* ── 位置持久化 ── */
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
  let saved: { x: number; y: number; viewportWidth: number; viewportHeight: number } | null = null
  try {
    const raw = localStorage.getItem(PERSONA_PET_POSITION_KEY)
    saved = raw ? JSON.parse(raw) : null
  } catch {
    saved = null
  }
  position.value = restorePetPosition(saved, buildContext())
}

function applyClamp(): void {
  position.value = clampPetPosition(position.value, buildContext())
  savePosition()
}

function resetPosition(): void {
  position.value = defaultPetPosition(buildContext())
  savePosition()
}

/* ── 拖动 ── */
let dragStart: { x: number; y: number; origin: PetPoint; pointerId: number } | null = null
let moved = false
let suppressClickUntil = 0

function onPointerDown(event: PointerEvent): void {
  if (event.button !== 0) return
  lastInteractionAt = Date.now()
  cancelAutoTimer()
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
  motionState.value = 'dragging'
  lastInteractionAt = Date.now()
  position.value = clampPetPosition(
    { x: dragStart.origin.x + dx, y: dragStart.origin.y + dy },
    buildContext(),
  )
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
    motionState.value = 'idle'
    savePosition()
    scheduleNext(60_000)
    return
  }

  motionState.value = 'idle'
  togglePanel()
}

function togglePanel(): void {
  if (Date.now() < suppressClickUntil) return
  panelOpen.value = !panelOpen.value
  lastInteractionAt = Date.now()
  if (panelOpen.value) cancelAutoTimer()
  else scheduleNext(60_000)
}

function closePanel(): void {
  panelOpen.value = false
  scheduleNext(60_000)
}

/* ── 自动巡游 ── */
function cancelAutoTimer(): void {
  if (autoTimer !== null) {
    window.clearTimeout(autoTimer)
    autoTimer = null
  }
}

function scheduleNext(delayMs: number): void {
  cancelAutoTimer()
  if (!autoMoveEnabled.value) return
  autoTimer = window.setTimeout(tryAutoMove, delayMs)
}

function tryAutoMove(): void {
  autoTimer = null
  const context = buildContext()
  if (!canAutoMove(context)) {
    motionState.value = 'paused'
    scheduleNext(60_000)
    return
  }
  const target = chooseAutoTarget(context)
  if (!target) {
    scheduleNext(60_000)
    return
  }
  motionState.value = 'moving'
  position.value = target
  window.setTimeout(handleMoveSettled, 1700)
}

function handleMoveSettled(): void {
  if (motionState.value !== 'moving') return
  // 中断时以当前实际位置为准重新夹一次，不写回未到达的目标
  position.value = clampPetPosition(position.value, buildContext())
  motionState.value = 'idle'
  savePosition()
  scheduleNext(randomBetween(60_000, 120_000))
}

function randomBetween(min: number, max: number): number {
  return Math.round(min + Math.random() * (max - min))
}

async function handleToggleAutoMove(value: boolean | string | number): Promise<void> {
  const next = Boolean(value)
  savingAutoMove.value = true
  try {
    await personaStore.saveSettings({ autoMoveEnabled: next })
    if (next) scheduleNext(randomBetween(8_000, 15_000))
    else cancelAutoTimer()
  } catch {
    // Store 已提示，开关值仍是服务端旧值，无需本地回滚
  } finally {
    savingAutoMove.value = false
  }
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

/* ── 生命周期 ── */
function handleResize(): void {
  isMobile.value = window.innerWidth <= 768
  applyClamp()
}

function handleVisibility(): void {
  if (document.visibilityState !== 'visible') {
    cancelAutoTimer()
    if (motionState.value === 'moving') motionState.value = 'paused'
  } else {
    scheduleNext(60_000)
  }
}

function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && panelOpen.value) closePanel()
}

function handleFocusIn(): void {
  hoverPaused = true
}

function handleFocusOut(): void {
  hoverPaused = false
}

onMounted(() => {
  restore()
  void personaStore.loadOverview()

  window.addEventListener('resize', handleResize)
  window.addEventListener('orientationchange', handleResize)
  document.addEventListener('visibilitychange', handleVisibility)
  document.addEventListener('keydown', handleKeydown)
  document.addEventListener('focusin', handleFocusIn)
  document.addEventListener('focusout', handleFocusOut)

  // 弹窗/抽屉出现时暂停巡游（Element Plus 统一用 .el-overlay）
  if (typeof MutationObserver !== 'undefined') {
    overlayObserver = new MutationObserver(() => {
      if (!document.querySelector('.el-overlay')) return
      cancelAutoTimer()
      if (motionState.value === 'moving') motionState.value = 'paused'
    })
    overlayObserver.observe(document.body, { childList: true, subtree: true })
  }

  // 首次 8~15 秒后再动，避免一进页面就飘
  scheduleNext(randomBetween(8_000, 15_000))
})

onBeforeUnmount(() => {
  cancelAutoTimer()
  overlayObserver?.disconnect()
  overlayObserver = null
  window.removeEventListener('resize', handleResize)
  window.removeEventListener('orientationchange', handleResize)
  document.removeEventListener('visibilitychange', handleVisibility)
  document.removeEventListener('keydown', handleKeydown)
  document.removeEventListener('focusin', handleFocusIn)
  document.removeEventListener('focusout', handleFocusOut)
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', onPointerUp)
  window.removeEventListener('pointercancel', onPointerUp)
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
  will-change: transform;
}

/* 只有自动巡游才开过渡；拖动时时长归零，避免拖影 */
.persona-pet--moving {
  transition: transform 1200ms cubic-bezier(0.22, 1, 0.36, 1);
}

.persona-pet--dragging {
  transition: none;
  cursor: grabbing;
}

.persona-pet__handle {
  position: relative;
  display: block;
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

.persona-pet__switch {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--el-border-color-light);
}

.persona-pet__switch-label {
  font-size: 12px;
  color: var(--el-text-color-regular);
}

.persona-pet__foot {
  display: flex;
  justify-content: space-between;
  margin-top: 4px;
}

.persona-pet--mobile .persona-pet__panel {
  width: 260px;
}

@media (prefers-reduced-motion: reduce) {
  .persona-pet--moving {
    transition: none;
  }
}
</style>