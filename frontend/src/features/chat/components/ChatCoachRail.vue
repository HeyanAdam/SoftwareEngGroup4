<template>
  <!-- 无 recommendation:view 时整栏不渲染，ChatPage 也不会发请求 -->
  <section v-if="canView" class="coach-rail" :class="{ 'coach-rail--compact': compact }" data-test="chat-coach-rail">
    <header class="coach-rail__head">
      <div class="coach-rail__head-row">
        <div class="coach-rail__brand">
          <span class="coach-rail__star" aria-hidden="true">✦</span>
          <span>AI 接着学</span>
        </div>
        <button
          v-if="coachCanRotate && coachPhase === 'READY'"
          type="button"
          class="coach-rail__rotate"
          data-test="rotate-recommendations"
          @click="handleRotate"
        >
          换一批
        </button>
      </div>
      <p class="coach-rail__subtitle">{{ subtitle }}</p>
    </header>

    <CoachSkeleton v-if="coachPhase === 'WAITING'" label="回答完成后，这里会出现针对这次提问的下一步建议…" />
    <CoachSkeleton v-else-if="coachPhase === 'LOADING'" />

    <div v-else-if="coachPhase === 'ERROR'" class="coach-rail__error" data-test="coach-error">
      <p class="coach-rail__error-text">{{ coachErrorMessage || '暂时没能生成建议' }}</p>
      <el-button size="small" @click="handleRetry">重试</el-button>
    </div>

    <template v-else-if="coachSpotlight">
      <TransitionGroup name="coach-list" tag="div" class="coach-rail__list">
        <RecommendationSpotlightCard
          :key="coachSpotlight.id"
          :item="coachSpotlight"
          :phase="itemPhase(coachSpotlight)"
          :can-update="canUpdate"
          @accept="handleAccept"
          @dismiss="handleDismiss"
          @practice="handlePractice"
          @preview="handlePreview"
          @open-plan="openPlan"
        />
      </TransitionGroup>

      <div v-if="coachSecondaryItems.length" class="coach-rail__secondary">
        <button
          type="button"
          class="coach-rail__secondary-toggle"
          :aria-expanded="secondaryExpanded"
          @click="secondaryExpanded = !secondaryExpanded"
        >
          <span>更多建议</span>
          <span class="coach-rail__secondary-count">{{ coachSecondaryItems.length }} 条</span>
          <span class="coach-rail__chevron" :class="{ 'coach-rail__chevron--open': secondaryExpanded }">⌄</span>
        </button>
        <TransitionGroup v-if="secondaryExpanded" name="coach-list" tag="div" class="coach-rail__secondary-list">
          <RecommendationSecondaryCard
            v-for="item in coachSecondaryItems"
            :key="item.id"
            :item="item"
            :phase="itemPhase(item)"
            :can-update="canUpdate"
            @accept="handleAccept"
            @dismiss="handleDismiss"
            @practice="handlePractice"
          />
        </TransitionGroup>
      </div>

      <p class="coach-rail__footnote">建议只基于这次答疑，不会读取其他会话。</p>
    </template>

    <template v-else-if="coachPhase === 'EMPTY' || coachPhase === 'READY'">
      <p v-if="coachExpired" class="coach-rail__expired">刚才的建议已过期，继续提问可获得新的建议。</p>
      <CoachEmptyState />
    </template>

    <CoachEmptyState
      v-else-if="coachPhase === 'IDLE'"
      title="提问后，这里会接着给下一步"
      hint="回答完成后，根据这次问题与薄弱点给出练习或知识补充。"
    />

    <div v-if="acceptToast" class="coach-rail__toast" role="status" data-test="coach-accept-toast">
      <span>{{ acceptToast.message }}</span>
      <button type="button" class="coach-rail__toast-link" @click="openPlan">查看</button>
    </div>

    <QuestionPreviewDialog
      v-model="coachPreviewVisible"
      :item="coachPreviewItem"
      @start-practice="handlePractice"
      @closed="closeCoachPreview"
    />

    <QuestionPracticeDialog
      v-model="coachPracticeVisible"
      :item="coachPracticeItem"
      @closed="handlePracticeClosed"
    />
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { PERMISSIONS } from '../../../shared/constants/permissions'
import { usePermission } from '../../../shared/utils/permission'
import CoachEmptyState from './CoachEmptyState.vue'
import CoachSkeleton from './CoachSkeleton.vue'
import RecommendationSpotlightCard from './RecommendationSpotlightCard.vue'
import RecommendationSecondaryCard from './RecommendationSecondaryCard.vue'
import QuestionPracticeDialog from './QuestionPracticeDialog.vue'
import QuestionPreviewDialog from './QuestionPreviewDialog.vue'
import type { ChatRecommendation } from '../recommendation.types'
import {
  acceptCoachRecommendation,
  closeCoachPractice,
  closeCoachPreview,
  coachCanRotate,
  coachErrorMessage,
  coachExpired,
  coachHeadline,
  coachPhase,
  coachPracticeItem,
  coachPracticeVisible,
  coachPreviewItem,
  coachPreviewVisible,
  coachSecondaryItems,
  coachSpotlight,
  coachVisibleItems,
  dismissCoachRecommendation,
  itemPhase,
  openCoachPreview,
  openCoachPractice,
  reportCoachImpressions,
  retryCoach,
  rotateCoachBatch,
  studyPlanPath,
  refreshAfterPractice,
} from '../chatCoach'

interface Props {
  /** 当前完成的助手消息 ID；null 代表还没完成，不显示推荐 */
  assistantMessageId: number | null
  compact?: boolean
}

const props = withDefaults(defineProps<Props>(), { compact: false })
const router = useRouter()
const { hasPermission } = usePermission()
const canView = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_VIEW))
const canUpdate = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_UPDATE))

const secondaryExpanded = ref(false)
const acceptToast = ref<{ message: string } | null>(null)
let toastTimer: ReturnType<typeof setTimeout> | null = null

const subtitle = computed(() => {
  if (!props.assistantMessageId && coachPhase.value === 'IDLE') {
    return '发送一个问题后，这里会给出针对性的下一步建议'
  }
  if (coachPhase.value === 'WAITING') return '正在等这次回答完成'
  if (coachPhase.value === 'LOADING') return '正在整理下一步建议'
  if (coachPhase.value === 'READY' && coachSpotlight.value) return coachHeadline.value
  if (coachPhase.value === 'EMPTY') return '这次答疑暂不需要额外练习'
  return '基于本次答疑的学习建议'
})

/** 推荐真正显示后再上报曝光，折叠的次要建议不算曝光 */
watch(
  () => coachVisibleItems.value.map((item) => `${item.id}:${item.status}`).join(','),
  async () => {
    await Promise.resolve()
    if (coachSpotlight.value) reportCoachImpressions()
  },
  { immediate: true },
)

async function handleAccept(item: ChatRecommendation): Promise<void> {
  const result = await acceptCoachRecommendation(item)
  if (!result.ok) {
    if (result.message) ElMessage.error(result.message)
    return
  }
  showToast(result.message)
}

async function handleDismiss(item: ChatRecommendation): Promise<void> {
  const result = await dismissCoachRecommendation(item)
  if (!result.ok && result.message) ElMessage.error(result.message)
}

function handlePractice(item: ChatRecommendation): void {
  openCoachPractice(item)
}

function handlePreview(item: ChatRecommendation): void {
  openCoachPreview(item)
}

function handleRotate(): void {
  rotateCoachBatch()
  secondaryExpanded.value = false
}

function handlePracticeClosed(): void {
  closeCoachPractice()
  void refreshAfterPractice()
}

function openPlan(): void {
  router.push(studyPlanPath())
}

function showToast(message: string): void {
  acceptToast.value = { message }
  if (toastTimer) clearTimeout(toastTimer)
  toastTimer = setTimeout(() => {
    acceptToast.value = null
  }, 5000)
}

async function handleRetry(): Promise<void> {
  await retryCoach()
}

onBeforeUnmount(() => {
  if (toastTimer) clearTimeout(toastTimer)
})
</script>

<style scoped>
.coach-rail {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}

.coach-rail__head {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.coach-rail__head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.coach-rail__rotate {
  padding: 2px 8px;
  border: 1px solid #cfe0ff;
  border-radius: 999px;
  font: inherit;
  font-size: 11px;
  line-height: 18px;
  color: #2f7cf6;
  cursor: pointer;
  background: #f5f9ff;
  transition:
    border-color 140ms ease,
    background 140ms ease;
}

.coach-rail__rotate:hover {
  border-color: #9fc2ff;
  background: #eaf2ff;
}

.coach-rail__brand {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 650;
  letter-spacing: 0.2px;
  color: var(--el-text-color-primary);
}

.coach-rail__star {
  color: #2f7cf6;
}

.coach-rail__subtitle {
  margin: 0;
  font-size: 11px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
}

.coach-rail__list,
.coach-rail__secondary-list {
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.coach-rail__secondary {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.coach-rail__secondary-toggle {
  display: flex;
  align-items: center;
  gap: 7px;
  width: 100%;
  padding: 7px 9px;
  border: 1px dashed var(--el-border-color-lighter);
  border-radius: 10px;
  font: inherit;
  font-size: 12px;
  color: var(--el-text-color-regular);
  text-align: left;
  cursor: pointer;
  background: transparent;
}

.coach-rail__secondary-count {
  margin-left: auto;
  color: var(--el-text-color-secondary);
}

.coach-rail__chevron {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  transition: transform 160ms ease;
}

.coach-rail__chevron--open {
  transform: rotate(180deg);
}

.coach-rail__error {
  padding: 14px;
  border: 1px solid #f2d6d3;
  border-radius: 14px;
  background: #fff9f8;
}

.coach-rail__error-text {
  margin: 0 0 9px;
  font-size: 12px;
  line-height: 1.6;
  color: #b84b43;
}

.coach-rail__expired {
  margin: 0;
  padding: 8px 10px;
  border-radius: 10px;
  font-size: 11px;
  line-height: 1.6;
  color: #9a6700;
  background: #fff8e8;
}

.coach-rail__footnote {
  margin: 2px 0 0;
  font-size: 10px;
  line-height: 1.5;
  color: var(--el-text-color-placeholder);
}

.coach-rail__toast {
  position: sticky;
  bottom: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 11px;
  border: 1px solid #c8ead9;
  border-radius: 10px;
  font-size: 12px;
  color: #157a52;
  background: #f0fbf5;
  box-shadow: 0 4px 14px rgb(21 122 82 / 12%);
}

.coach-rail__toast-link {
  padding: 0;
  border: 0;
  font: inherit;
  font-size: 12px;
  color: #2f7cf6;
  cursor: pointer;
  background: transparent;
}

.coach-list-enter-active,
.coach-list-leave-active {
  transition:
    opacity 180ms ease,
    transform 180ms ease;
}

.coach-list-enter-from {
  opacity: 0;
  transform: translateY(8px);
}

.coach-list-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

.coach-rail--compact {
  gap: 10px;
}

@media (prefers-reduced-motion: reduce) {
  .coach-list-enter-active,
  .coach-list-leave-active,
  .coach-rail__chevron {
    transition: none;
  }
}
</style>
