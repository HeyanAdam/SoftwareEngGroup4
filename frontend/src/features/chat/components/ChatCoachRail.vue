<template>
  <!-- 无 recommendation:view 时整栏不渲染，ChatPage 也不会发请求 -->
  <section v-if="canView" class="coach-rail" :class="{ 'coach-rail--compact': compact }" data-test="chat-coach-rail">
    <header class="coach-rail__head">
      <div class="coach-rail__head-row">
        <div class="coach-rail__brand">
          <span class="coach-rail__star" aria-hidden="true">✦</span>
          <span>学习画像推荐</span>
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

    <CoachSkeleton v-if="coachPhase === 'WAITING'" label="正在等待学习行为积累到推荐条件…" />
    <CoachSkeleton v-else-if="coachPhase === 'LOADING'" label="正在读取近期学习画像…" />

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
        <p class="coach-rail__secondary-title">当前共 {{ coachVisibleItems.length }} 条建议</p>
        <TransitionGroup name="coach-list" tag="div" class="coach-rail__secondary-list">
          <RecommendationSecondaryCard
            v-for="item in coachSecondaryItems"
            :key="item.id"
            :item="item"
            :phase="itemPhase(item)"
            :can-update="canUpdate"
            @accept="handleAccept"
            @dismiss="handleDismiss"
            @practice="handlePractice"
            @preview="handlePreview"
          />
        </TransitionGroup>
      </div>

      <p class="coach-rail__footnote">
        根据近期提问、答题正确率和知识点掌握度生成；单次提问只更新画像，不会固定生成新题。
      </p>
    </template>

    <template v-else-if="coachPhase === 'EMPTY' || coachPhase === 'READY'">
      <p v-if="coachExpired" class="coach-rail__expired">
        这条建议已过期，新的学习行为达到条件后会再次更新。
      </p>
      <CoachEmptyState />
    </template>

    <CoachEmptyState
      v-else-if="coachPhase === 'IDLE'"
      title="开始学习后，这里会根据近期画像给下一步"
      hint="系统会综合提问、答题、正确率和知识点掌握度，达到推荐条件后给出练习。"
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
  compact?: boolean
}

const props = withDefaults(defineProps<Props>(), { compact: false })
const router = useRouter()
const { hasPermission } = usePermission()
const canView = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_VIEW))
const canUpdate = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_UPDATE))

const acceptToast = ref<{ message: string } | null>(null)
let toastTimer: ReturnType<typeof setTimeout> | null = null

const subtitle = computed(() => {
  if (coachPhase.value === 'IDLE') return '系统会持续观察近期学习行为'
  if (coachPhase.value === 'WAITING') return '正在等待画像达到推荐条件'
  if (coachPhase.value === 'LOADING') return '正在读取近期学习画像'
  if (coachPhase.value === 'READY' && coachSpotlight.value) return coachHeadline.value
  if (coachPhase.value === 'EMPTY') return '当前画像暂时不需要额外练习'
  return '基于近期学习行为的学习建议'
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

async function handleRotate(): Promise<void> {
  await rotateCoachBatch()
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
  border: 1px solid #cde4bf;
  border-radius: 999px;
  font: inherit;
  font-size: 11px;
  line-height: 18px;
  color: var(--app-color-primary);
  cursor: pointer;
  background: #f5faef;
  transition:
    border-color 140ms ease,
    background 140ms ease;
}

.coach-rail__rotate:hover {
  border-color: #a8cc9c;
  background: #e8f4dd;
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
  color: var(--app-color-primary);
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

.coach-rail__secondary-title {
  margin: 2px 0 0;
  font-size: 11px;
  color: var(--el-text-color-secondary);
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
  border: 1px solid #cbe4bc;
  border-radius: 10px;
  font-size: 12px;
  color: var(--app-color-primary-strong);
  background: linear-gradient(135deg, #edf7e5, #f9fdf5);
  box-shadow: 0 7px 18px rgb(78 126 78 / 12%);
}

.coach-rail__toast-link {
  padding: 0;
  border: 0;
  font: inherit;
  font-size: 12px;
  color: var(--app-color-primary);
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
