<template>
  <div class="study-plan" data-persona-avoid>
    <AppPageHeader
      title="学习计划"
      :description="plan && !emptyPlan ? `${plan.title || '今日学习计划'} · ${plan.planDate}` : ''"
    >
      <template #actions>
        <AppStatusTag v-if="dataMode === 'mock'" type="warning">Mock 数据</AppStatusTag>
        <el-button size="small" @click="openSettings">学习设置</el-button>
        <el-button
          v-if="plan && !emptyPlan"
          size="small"
          :loading="loadingPlan"
          @click="handleRefresh"
        >
          刷新
        </el-button>
      </template>
    </AppPageHeader>

    <div class="study-plan__grid">
      <main class="study-plan__main">
        <AppAsyncState :loading="loadingPlan && !plan" :loading-rows="6">
          <ExamCountdown
            v-if="plan && (plan.examDate || plan.daysUntilExam !== null)"
            :exam-date="plan.examDate"
            :days-until-exam="plan.daysUntilExam"
          />

          <AppErrorState v-if="errorMessage" title="今日计划加载失败" :message="errorMessage">
            <template #actions>
              <el-button v-if="needsGoal" size="small" type="primary" @click="openSettings">
                填写备考目标
              </el-button>
              <el-button size="small" :loading="loadingPlan" @click="handleRefresh">重试</el-button>
            </template>
          </AppErrorState>

          <!-- 空态与错误互斥：网络异常只显示错误卡（契约 9.1） -->
          <AppEmptyState
            v-else-if="emptyPlan"
            title="还没有今日任务"
            :description="emptyDescription"
          >
            <template #actions>
              <el-button
                v-if="canManageTasks"
                type="primary"
                :loading="savingTask"
                @click="openCreateTask"
              >
                添加任务
              </el-button>
              <el-button v-if="canGeneratePlan" :loading="loadingPlan" @click="handleGenerate">
                AI 生成计划
              </el-button>
              <el-button v-if="canGeneratePlan" @click="openSettings">先完善学习目标</el-button>
            </template>
          </AppEmptyState>

          <template v-else-if="plan">
            <TodayStudySummary :summary="plan.summary" />

            <TodayTaskList
              :tasks="plan.tasks"
              :submitting-ids="submittingTaskIds"
              :can-manage="canManageTasks"
              @toggle="handleToggle"
              @add="openCreateTask"
              @edit="openEditTask"
              @remove="handleRemoveTask"
            />
          </template>

          <WeeklyDiagnosisCard
            :report="weeklyReport"
            :loading="loadingWeeklyReport"
            :error-message="weeklyReportErrorMessage"
            @retry="handleRetryWeeklyReport"
          />
        </AppAsyncState>
      </main>

      <aside v-if="canViewRecommendations" class="study-plan__rail">
        <RecommendationRail
          :items="recommendations"
          :loading="railLoading"
          :error-message="recommendationErrorMessage"
          :accepting-ids="acceptingRecommendationIds"
          context-label="根据今日计划推荐"
          @accept="handleAccept"
          @dismiss="handleDismiss"
          @retry="handleRetryRecommendations"
        />
      </aside>
    </div>

    <StudyTaskEditor
      v-model="taskEditorVisible"
      :task="editingTask"
      :loading="savingTask"
      @save="handleSaveTask"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'
import { PERMISSIONS } from '../../shared/constants/permissions'
import { usePermission } from '../../shared/utils/permission'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppEmptyState from '../../shared/components/AppEmptyState.vue'
import AppErrorState from '../../shared/components/AppErrorState.vue'
import AppStatusTag from '../../shared/components/AppStatusTag.vue'
import { useInsightStore } from '../../app/stores/insight'
import RecommendationRail from '../insight/components/RecommendationRail.vue'
import type { Recommendation } from '../insight/types'
import ExamCountdown from './components/ExamCountdown.vue'
import StudyTaskEditor from './components/StudyTaskEditor.vue'
import TodayStudySummary from './components/TodayStudySummary.vue'
import TodayTaskList from './components/TodayTaskList.vue'
import WeeklyDiagnosisCard from './components/WeeklyDiagnosisCard.vue'
import type { StudyTask, StudyTaskWritePayload } from './types'
import { isPlanEmpty, nextToggleStatus } from './utils'

/** 契约 8.1：403 缺少接口权限时的业务码 */
const PERMISSION_DENIED_CODE = 10008
const NO_EXAM_GOAL_CODE = 10000

/**
 * 学习计划页（前端 A）
 * 契约：5.1 今日计划、5.2 生成、5.3 任务状态、5.4 推荐、5.11 周报；状态处理 9.1 / 9.2。
 * 加载顺序：今日计划 → 推荐 → 周报；推荐与周报失败不阻塞任务列表。
 */
const store = useInsightStore()
const router = useRouter()
const {
  todayPlan,
  weeklyReport,
  recommendations,
  loadingPlan,
  loadingRecommendations,
  loadingWeeklyReport,
  submittingTaskIds,
  savingTask,
  acceptingRecommendationIds,
  errorMessage,
  recommendationErrorMessage,
  weeklyReportErrorMessage,
  lastErrorCode,
  dataMode,
} = storeToRefs(store)

const { hasPermission } = usePermission()
const canViewRecommendations = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_VIEW))
const canGeneratePlan = computed(() => hasPermission(PERMISSIONS.STUDY_PLAN_CREATE))
const canManageTasks = computed(() => hasPermission(PERMISSIONS.STUDY_TASK_UPDATE))

const emptyDescription = computed(() =>
  !canManageTasks.value && !canGeneratePlan.value
    ? '当前账号没有管理任务的权限。'
    : '可以自己添加一个明确的小目标，也可以让 AI 根据你的备考目标、基础水平和每周可学习时间生成今日任务。',
)

const plan = computed(() => todayPlan.value)
const emptyPlan = computed(() => isPlanEmpty(todayPlan.value))
const needsGoal = computed(
  () => lastErrorCode.value === NO_EXAM_GOAL_CODE || errorMessage.value.includes('备考目标'),
)

const taskEditorVisible = ref(false)
const editingTask = ref<StudyTask | null>(null)

/**
 * 推荐栏加载态：推荐请求未开始时（今日计划还在加载）也按 loading 渲染骨架屏。
 * 否则首屏会先闪一下“暂时没有推荐”的空态，再跳到骨架屏（指南 14：loading/empty 不闪烁）。
 */
const railLoading = computed(
  () => loadingRecommendations.value || (loadingPlan.value && recommendations.value.length === 0),
)

onMounted(async () => {
  await store.loadTodayStudy()
  // 契约 9.1：403 + 10008 走现有无权限页，不在页内伪装成普通错误
  if (store.lastErrorCode === PERMISSION_DENIED_CODE) {
    void router.push({ path: '/403', query: { code: String(PERMISSION_DENIED_CODE) } })
    return
  }
  void store.loadRecommendations('TODAY', 'NONE')
  void store.loadWeeklyReport()
})

function handleRefresh(): void {
  void store.loadTodayStudy()
}

function handleGenerate(): void {
  void store.generateTodayStudy()
}

function openSettings(): void {
  void router.push('/settings')
}

function openCreateTask(): void {
  editingTask.value = null
  taskEditorVisible.value = true
}

function openEditTask(task: StudyTask): void {
  editingTask.value = task
  taskEditorVisible.value = true
}

async function handleSaveTask(payload: StudyTaskWritePayload): Promise<void> {
  const ok = editingTask.value
    ? await store.editTask(editingTask.value.id, payload)
    : await store.createTask(payload)
  if (!ok) return
  taskEditorVisible.value = false
  ElMessage.success(editingTask.value ? '任务已更新' : '任务已添加')
  editingTask.value = null
}

async function handleRemoveTask(task: StudyTask): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除「${task.title}」？`, '删除任务', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  const ok = await store.removeTask(task.id)
  if (ok) ElMessage.success('任务已删除')
}

/** 任务完成 / 取消完成（契约 9.2，409 由 Store 统一处理） */
function handleToggle(task: StudyTask): void {
  void store.updateTaskStatus(task.id, nextToggleStatus(task.status))
}

/** 接受推荐：成功后提示“已加入今日任务”（契约指南 11 节）；失败由推荐区自行展示 */
async function handleAccept(item: Recommendation): Promise<void> {
  const accepted = await store.acceptRecommendation(item.id)
  if (accepted) ElMessage.success('已加入今日任务')
}

function handleDismiss(item: Recommendation): void {
  void store.dismissRecommendation(item.id)
}

function handleRetryRecommendations(): void {
  void store.loadRecommendations('TODAY', 'NONE')
}

function handleRetryWeeklyReport(): void {
  void store.loadWeeklyReport()
}
</script>

<style scoped>
.study-plan {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  min-width: 0;
}

/* 纵向间距由父容器统一承担 */
.study-plan :deep(.app-page-header) {
  margin-bottom: 0;
}

.study-plan__grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  align-items: start;
  gap: var(--app-space-4);
}

.study-plan__main {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

/* 共享异步态承接纵向间距 */
.study-plan__main :deep(.app-async-state) {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.study-plan__rail {
  position: sticky;
  top: var(--app-space-3);
  min-width: 0;
}

@media (max-width: 1200px) {
  .study-plan__grid {
    grid-template-columns: minmax(0, 1fr) 260px;
  }
}

@media (max-width: 900px) {
  .study-plan__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .study-plan__rail {
    position: static;
  }
}
</style>
