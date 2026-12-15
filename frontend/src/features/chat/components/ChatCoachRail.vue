<template>
  <!-- 无 recommendation:view 时整栏不渲染，ChatPage 也不会发请求 -->
  <section
    v-if="canView"
    class="coach-rail"
    :class="{ 'coach-rail--compact': compact, 'coach-rail--standalone': standalone }"
    data-test="chat-coach-rail"
  >
    <header class="coach-rail__head">
      <div class="coach-rail__head-row">
        <div class="coach-rail__brand">
          <span class="coach-rail__star" aria-hidden="true">✦</span>
          <span>学习画像推荐</span>
        </div>
        <div class="coach-rail__head-actions">
          <button
            v-if="!standalone"
            type="button"
            class="coach-rail__link"
            data-test="open-full-recommendations"
            @click="openRecommendations"
          >
            完整画像
          </button>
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
      </div>
      <p class="coach-rail__subtitle">{{ subtitle }}</p>
    </header>

    <CoachSkeleton v-if="coachPhase === 'WAITING'" label="正在等待学习行为积累到推荐条件…" />
    <CoachSkeleton v-else-if="coachPhase === 'LOADING'" label="正在读取近期学习画像…" />

    <div v-else-if="coachPhase === 'ERROR'" class="coach-rail__error" data-test="coach-error">
      <p class="coach-rail__error-text">{{ coachErrorMessage || '暂时没能生成建议' }}</p>
      <el-button size="small" @click="handleRetry">重试</el-button>
    </div>

    <template v-else>
      <CoachProfilePanel v-if="coachRealtimeStatus" :status="coachRealtimeStatus" />

      <template v-if="coachSpotlight">
        <p class="coach-rail__secondary-title">
          当前共 {{ coachVisibleItems.length }} 条可执行建议
        </p>
        <TransitionGroup name="coach-list" tag="div" class="coach-rail__list">
          <div v-for="(item, index) in coachVisibleItems" :key="item.id" class="coach-rail__card">
            <span v-if="index > 0" class="coach-rail__card-order">备选建议 {{ index + 1 }}</span>
            <RecommendationSpotlightCard
              :item="item"
              :phase="itemPhase(item)"
              :can-update="canUpdate"
              @accept="handleAccept"
              @dismiss="handleDismiss"
              @practice="handlePractice"
              @preview="handlePreview"
              @open-plan="openPlan"
            />
          </div>
        </TransitionGroup>

        <p class="coach-rail__footnote">
          每次提问先给出知识点补充；画像达到重复求助、错题或高困惑条件后再升级为专项练习。
        </p>
      </template>

      <template v-else-if="coachPhase === 'EMPTY' || coachPhase === 'READY'">
        <p v-if="coachExpired" class="coach-rail__expired">
          这条建议已过期，新的学习行为达到条件后会再次更新。
        </p>
        <CoachEmptyState :title="emptyTitle" :hint="emptyHint" />
      </template>

      <CoachEmptyState
        v-else-if="coachPhase === 'IDLE'"
        title="开始学习后，这里会根据近期画像给下一步"
        hint="系统会综合提问、答题、正确率和知识点掌握度，达到推荐条件后给出练习。"
      />
    </template>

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
import CoachProfilePanel from './CoachProfilePanel.vue'
import CoachSkeleton from './CoachSkeleton.vue'
import RecommendationSpotlightCard from './RecommendationSpotlightCard.vue'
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
  coachRealtimeStatus,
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
  standalone?: boolean
}

withDefaults(defineProps<Props>(), { compact: false, standalone: false })
const router = useRouter()
const { hasPermission } = usePermission()
const canView = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_VIEW))
const canUpdate = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_UPDATE))

const acceptToast = ref<{ message: string } | null>(null)
let toastTimer: ReturnType<typeof setTimeout> | null = null

const subtitle = computed(() => {
  if (coachRealtimeStatus.value?.state === 'STALE') return '最近 24 小时未收到新的实时画像'
  if (coachRealtimeStatus.value?.state === 'GENERATING') return 'AI 正在结合最近提问补充练习'
  if (coachRealtimeStatus.value?.state === 'NO_PROFILE') return '提问或答题后会形成实时学习画像'
  if (coachPhase.value === 'IDLE') return '系统会持续观察近期学习行为'
  if (coachPhase.value === 'WAITING') return '正在等待画像达到推荐条件'
  if (coachPhase.value === 'LOADING') return '正在读取近期学习画像'
  if (coachPhase.value === 'READY' && coachSpotlight.value) return coachHeadline.value
  if (coachPhase.value === 'EMPTY') return '画像状态正常，当前没有可展示的新推荐'
  return '基于近期学习行为的学习建议'
})

const emptyTitle = computed(() => {
  switch (coachRealtimeStatus.value?.state) {
    case 'STALE':
      return '实时画像暂时没有更新'
    case 'NO_PROFILE':
      return '还没有形成实时学习画像'
    case 'WAITING':
      return '正在等待推荐触发条件'
    case 'GENERATING':
      return 'AI 正在补充个性化练习'
    case 'NO_CANDIDATE':
      return '当前暂时没有合适的新题'
    default:
      return '当前暂无可展示的实时推荐'
  }
})

const emptyHint = computed(() => {
  switch (coachRealtimeStatus.value?.state) {
    case 'STALE':
      return '最近 24 小时没有新的画像写入，实时流作业可能未运行；旧推荐不会继续冒充当前结果。'
    case 'NO_PROFILE':
      return '先在 AI 答疑中提问或完成练习，系统收到学习行为后会自动开始计算。'
    case 'WAITING':
      return '上方已展示各项触发进度；满足任意一项后，系统会自动选题并推送。'
    case 'GENERATING':
      return '生成完成后会自动出现在这里，无需反复刷新或重复提问。'
    case 'NO_CANDIDATE':
      return '画像已经达到触发条件，但题目可能做过、在冷却期内，或题库暂时没有匹配题。'
    default:
      return '有新推荐时页面会自动更新，上方画像会说明系统当前状态。'
  }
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

function openRecommendations(): void {
  void router.push('/recommendations')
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

.coach-rail__head-actions {
  display: flex;
  align-items: center;
  gap: 5px;
}

.coach-rail__rotate,
.coach-rail__link {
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

.coach-rail__link {
  border-color: transparent;
  background: transparent;
  color: var(--el-text-color-secondary);
}

.coach-rail__rotate:hover,
.coach-rail__link:hover {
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

.coach-rail__list {
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.coach-rail__secondary-title {
  margin: 0;
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

.coach-rail__card {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.coach-rail__card-order {
  padding-left: 4px;
  font-size: 10px;
  color: var(--el-text-color-secondary);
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

.coach-rail--standalone {
  gap: 16px;
}

.coach-rail--standalone .coach-rail__head {
  padding: 18px 20px;
  border: 1px solid var(--app-color-border);
  border-radius: 20px;
  background: #ffffff;
  box-shadow: var(--app-shadow-card);
}

.coach-rail--standalone .coach-rail__brand {
  font-size: 18px;
}

.coach-rail--standalone .coach-rail__subtitle {
  font-size: 12px;
}

.coach-rail--standalone .coach-rail__list {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  align-items: start;
  gap: 14px;
}

@media (max-width: 980px) {
  .coach-rail--standalone .coach-rail__list {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .coach-list-enter-active,
  .coach-list-leave-active {
    transition: none;
  }
}
</style>
