<template>
  <div class="report-page" data-persona-avoid>
    <AppPageHeader title="学情报告" description="用真实练习记录生成学情雷达、薄弱点和本周诊断">
      <template #actions>
        <el-button size="small" :loading="refreshing" @click="refreshAll">刷新</el-button>
        <el-button
          v-if="canGeneratePlan"
          data-test="report-generate-plan"
          size="small"
          type="success"
          plain
          :loading="generating"
          :disabled="generating"
          @click="handleGeneratePlan"
        >
          生成明日任务
        </el-button>
        <el-button size="small" type="primary" @click="router.push('/practice')">去练习提升</el-button>
      </template>
    </AppPageHeader>

    <section v-if="masteryLoaded && masteryItems.length" class="report-page__overview" aria-label="学情概览">
      <div>
        <span>已学习知识点</span>
        <strong>{{ masteryItems.length }}</strong>
      </div>
      <div>
        <span>平均掌握度</span>
        <strong>{{ percent(averageMastery) }}</strong>
      </div>
      <div>
        <span>需要补强</span>
        <strong>{{ weakItems.length }}</strong>
      </div>
    </section>

    <!-- 掌握度：无数据时空说明，不画全 0 雷达 -->
    <AppSectionCard title="学情雷达">
      <AppAsyncState
        :loading="loadingMastery && !masteryLoaded"
        :error="masteryError"
        :empty="masteryLoaded && masteryItems.length === 0"
        empty-title="暂无掌握度数据"
        @retry="loadMastery"
      >
        <MasteryRadarChart :items="masteryItems" />
        <ul class="report-page__list">
          <li v-for="item in sortedItems" :key="item.knowledgePointId">
            <button
              type="button"
              class="report-page__row report-page__row--clickable"
              data-test="report-mastery-row"
              :disabled="!item.deepLink"
              @click="openKnowledgePoint(item)"
            >
              <span>{{ item.name }}</span>
              <span class="report-page__muted">
                {{ item.subject }} · {{ percent(item.masteryScore) }} · {{ item.weaknessLabel }}
              </span>
            </button>
          </li>
        </ul>
      </AppAsyncState>
    </AppSectionCard>

    <!-- 周报：复用现有 client；未生成时明确说明，失败不阻塞掌握度 -->
    <AppSectionCard title="本周诊断">
      <AppAsyncState
        :loading="loadingWeekly"
        :error="weeklyError"
        @retry="loadWeekly"
      >
        <p v-if="!weeklyReport || weeklyReport.reportId === null" class="report-page__muted">
          本周报告尚未生成
        </p>
        <template v-else>
          <p class="report-page__summary">{{ weeklyReport.summary }}</p>
          <p class="report-page__muted">
            完成率 {{ percent(weeklyReport.completionRate) }} · 学习 {{ weeklyReport.studyMinutes }} 分钟
          </p>
          <ul v-if="weeklyReport.nextActions?.length" class="report-page__list">
            <li v-for="(action, idx) in weeklyReport.nextActions" :key="idx">{{ action }}</li>
          </ul>
        </template>
      </AppAsyncState>
    </AppSectionCard>

    <!-- 院校趋势：复用丁的 getMajorTrend + TrendChart；无权限不显示，无目标院校不画空图 -->
    <AppSectionCard v-if="canViewSchool" title="院校趋势" :description="schoolDescription">
      <AppAsyncState
        :loading="loadingSchool && !schoolLoaded"
        :error="schoolError"
        :empty="schoolLoaded && trendPoints.length === 0"
        :empty-title="schoolEmptyTitle"
        :empty-description="schoolEmptyDescription"
        @retry="loadSchool"
      >
        <TrendChart :points="trendPoints" :height="240" />
      </AppAsyncState>
    </AppSectionCard>

    <!-- 最近模考：复用丙的 listMockPapers；只展示已提交/已判分记录 -->
    <AppSectionCard v-if="canViewMock" title="最近模考" description="最近的模考记录与得分">
      <AppAsyncState
        :loading="loadingMock && !mockLoaded"
        :error="mockError"
        :empty="mockLoaded && recentMocks.length === 0"
        empty-title="暂无模考记录"
        empty-description="完成一次模考后会在这里展示"
        @retry="loadMock"
      >
        <ul class="report-page__list">
          <li v-for="paper in recentMocks" :key="paper.paperId">
            <button
              type="button"
              class="report-page__row report-page__row--clickable"
              data-test="report-mock-row"
              @click="goMockReport(paper)"
            >
              <span class="report-page__row-main">
                <span class="report-page__row-title">{{ paper.title }}</span>
                <span class="report-page__muted">
                  {{ paper.subject }} · {{ shortDateTime(paper.submittedAt) }}
                </span>
              </span>
              <span class="report-page__muted">
                {{ mockPaperStatusLabel(paper.status) }} · {{ mockPaperScoreLabel(paper) }}
              </span>
            </button>
          </li>
        </ul>
      </AppAsyncState>
    </AppSectionCard>

    <!-- 最近复试：复用戊的 fetchInterviewSessionPage；点击进入会话详情 -->
    <AppSectionCard v-if="canViewInterview" title="最近复试" description="最近的复试训练会话">
      <AppAsyncState
        :loading="loadingInterview && !interviewLoaded"
        :error="interviewError"
        :empty="interviewLoaded && recentInterviews.length === 0"
        empty-title="暂无复试记录"
        empty-description="完成一次复试训练后会在这里展示"
        @retry="loadInterview"
      >
        <ul class="report-page__list">
          <li v-for="session in recentInterviews" :key="session.id">
            <button
              type="button"
              class="report-page__row report-page__row--clickable"
              data-test="report-interview-row"
              @click="goInterviewSession(session)"
            >
              <span class="report-page__row-main">
                <span class="report-page__row-title">{{ session.questionContent }}</span>
                <span class="report-page__muted">
                  {{ shortDateTime(session.submittedAt ?? session.createTime) }}
                </span>
              </span>
              <span class="report-page__muted">{{ interviewStatusLabel(session.status) }}</span>
            </button>
          </li>
        </ul>
      </AppAsyncState>
    </AppSectionCard>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { PERMISSIONS } from '../../shared/constants/permissions'
import { resolveDeepLink } from '../../shared/deeplink'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import { usePermission } from '../../shared/utils/permission'
import { fetchInterviewSessionPage } from '../interview/api'
import type { InterviewSessionListItem } from '../interview/types'
import { listMockPapers } from '../mockexam/api/mockExam.api'
import type { PaperListItem } from '../mockexam/types'
import { getMajorTrend } from '../school/api/school.api'
import TrendChart from '../school/components/TrendChart.vue'
import type { TrendPoint } from '../school/types'
import { fetchWeeklyReport, generateTodayPlan } from '../studyplan/api/studyplan.api'
import type { WeeklyStudyReportSummary } from '../studyplan/types'
import { fetchTodayOverview } from '../today/api/today.api'
import type { TodayTargetSchool } from '../today/types'
import { fetchKnowledgeStates } from './api/knowledgeState.api'
import MasteryRadarChart from './components/MasteryRadarChart.vue'
import type { KnowledgeStateItem } from './types'
import {
  interviewStatusLabel,
  mockPaperScoreLabel,
  mockPaperStatusLabel,
  recentMockPapers,
  shortDateTime,
} from './utils'

const router = useRouter()
const { hasPermission } = usePermission()

const canGeneratePlan = computed(() => hasPermission(PERMISSIONS.STUDY_PLAN_CREATE))
const canViewSchool = computed(() => hasPermission(PERMISSIONS.SCHOOL_VIEW))
const canViewMock = computed(() => hasPermission(PERMISSIONS.MOCK_VIEW))
const canViewInterview = computed(() => hasPermission(PERMISSIONS.INTERVIEW_VIEW))

/** 0~1 的分数按百分比展示，保留整数（与今日页展示口径一致） */
function percent(score: number): string {
  return `${Math.round(score * 100)}%`
}

const masteryItems = ref<KnowledgeStateItem[]>([])
const masteryLoaded = ref(false)
const loadingMastery = ref(false)
const masteryError = ref('')

const weeklyReport = ref<WeeklyStudyReportSummary | null>(null)
const loadingWeekly = ref(false)
const weeklyError = ref('')

const targetSchool = ref<TodayTargetSchool | null>(null)
const trendPoints = ref<TrendPoint[]>([])
const schoolLoaded = ref(false)
const loadingSchool = ref(false)
const schoolError = ref('')

const mockPapers = ref<PaperListItem[]>([])
const mockLoaded = ref(false)
const loadingMock = ref(false)
const mockError = ref('')

const interviewSessions = ref<InterviewSessionListItem[]>([])
const interviewLoaded = ref(false)
const loadingInterview = ref(false)
const interviewError = ref('')

const generating = ref(false)

/** 按薄弱优先排序：掌握度升序，服务端已给标签与分数，前端只排序展示 */
const sortedItems = computed(() =>
  [...masteryItems.value].sort((a, b) => a.masteryScore - b.masteryScore),
)
const weakItems = computed(() => masteryItems.value.filter((item) => item.masteryScore < 0.6))
const averageMastery = computed(() => {
  if (!masteryItems.value.length) return 0
  return masteryItems.value.reduce((sum, item) => sum + item.masteryScore, 0) / masteryItems.value.length
})

const hasTargetSchool = computed(() => Boolean(targetSchool.value?.schoolMajorId))
const schoolDescription = computed(() => {
  const school = targetSchool.value
  if (!school) return '目标院校专业近三年分数线趋势'
  const parts = [school.schoolName, school.majorName].filter(Boolean)
  return parts.length ? parts.join(' · ') : '目标院校专业近三年分数线趋势'
})
const schoolEmptyTitle = computed(() =>
  hasTargetSchool.value ? '暂无院校趋势数据' : '尚未设置目标院校',
)
const schoolEmptyDescription = computed(() =>
  hasTargetSchool.value
    ? '目标院校专业还没有近三年分数线数据'
    : '可在「我」中完善目标院校后再查看趋势',
)

const recentMocks = computed(() => recentMockPapers(mockPapers.value, 3))
const recentInterviews = computed(() => interviewSessions.value.slice(0, 3))

const refreshing = computed(
  () =>
    loadingMastery.value ||
    loadingWeekly.value ||
    loadingSchool.value ||
    loadingMock.value ||
    loadingInterview.value,
)

async function loadMastery(): Promise<void> {
  loadingMastery.value = true
  masteryError.value = ''
  try {
    const res = await fetchKnowledgeStates({ page: 1, size: 100 })
    masteryItems.value = res.items
    masteryLoaded.value = true
  } catch (err) {
    masteryError.value = err instanceof Error ? err.message : '掌握度加载失败'
    masteryItems.value = []
    masteryLoaded.value = true
  } finally {
    loadingMastery.value = false
  }
}

async function loadWeekly(): Promise<void> {
  loadingWeekly.value = true
  weeklyError.value = ''
  try {
    weeklyReport.value = await fetchWeeklyReport()
  } catch (err) {
    weeklyError.value = err instanceof Error ? err.message : '周报加载失败'
    weeklyReport.value = null
  } finally {
    loadingWeekly.value = false
  }
}

/** 目标院校的 schoolMajorId 来自今日概览的 user.targetSchool；无权限/失败只影响本区块 */
async function loadSchool(): Promise<void> {
  if (!canViewSchool.value) return
  loadingSchool.value = true
  schoolError.value = ''
  try {
    const overview = await fetchTodayOverview()
    const school = overview.user.targetSchool
    targetSchool.value = school
    if (!school?.schoolMajorId) {
      trendPoints.value = []
      return
    }
    trendPoints.value = await getMajorTrend(school.schoolMajorId, 3)
  } catch (err) {
    schoolError.value = err instanceof Error ? err.message : '院校趋势加载失败'
    trendPoints.value = []
  } finally {
    schoolLoaded.value = true
    loadingSchool.value = false
  }
}

async function loadMock(): Promise<void> {
  if (!canViewMock.value) return
  loadingMock.value = true
  mockError.value = ''
  try {
    const res = await listMockPapers(1, 5)
    mockPapers.value = res.items
  } catch (err) {
    mockError.value = err instanceof Error ? err.message : '模考记录加载失败'
    mockPapers.value = []
  } finally {
    mockLoaded.value = true
    loadingMock.value = false
  }
}

async function loadInterview(): Promise<void> {
  if (!canViewInterview.value) return
  loadingInterview.value = true
  interviewError.value = ''
  try {
    const res = await fetchInterviewSessionPage(1, 3)
    interviewSessions.value = res.items
  } catch (err) {
    interviewError.value = err instanceof Error ? err.message : '复试记录加载失败'
    interviewSessions.value = []
  } finally {
    interviewLoaded.value = true
    loadingInterview.value = false
  }
}

/** 各区块独立加载：一个失败只影响自己的错误态，其余照常展示 */
async function refreshAll(): Promise<void> {
  await Promise.allSettled([
    loadMastery(),
    loadWeekly(),
    loadSchool(),
    loadMock(),
    loadInterview(),
  ])
}

/** 掌握度跳转统一走 deepLink 白名单校验，不拼路径 */
function openKnowledgePoint(item: KnowledgeStateItem): void {
  if (!item.deepLink) return
  void router.push(resolveDeepLink(item.deepLink))
}

/** 模考报告用命名路由传参，避免手工拼接字符串路径 */
function goMockReport(paper: PaperListItem): void {
  void router.push({ name: 'PracticeMockReport', params: { paperId: paper.paperId } })
}

function goInterviewSession(session: InterviewSessionListItem): void {
  void router.push({ name: 'PracticeInterviewSession', params: { sessionId: session.id } })
}

async function handleGeneratePlan(): Promise<void> {
  if (generating.value) return
  generating.value = true
  try {
    await generateTodayPlan()
    ElMessage.success('已生成学习任务，报告数据已刷新')
    // 今日页下次进入会重新拉取 overview，这里刷新报告各区块即可
    await refreshAll()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '生成明日任务失败，请稍后重试')
  } finally {
    generating.value = false
  }
}

onMounted(() => {
  void refreshAll()
})
</script>

<style scoped>
.report-page {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.report-page__overview {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.report-page__overview > div {
  display: flex;
  min-height: 92px;
  flex-direction: column;
  justify-content: center;
  padding: 14px 16px;
  border: 1px solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: linear-gradient(145deg, #f7fbf4, #fff);
}

.report-page__overview span {
  color: var(--app-color-text-muted);
  font-size: 12px;
}

.report-page__overview strong {
  margin-top: 5px;
  font-size: 25px;
  color: var(--app-color-primary-strong);
}

.report-page__list {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
}
.report-page__row {
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
  border: 0;
  border-bottom: 1px solid var(--app-color-border);
  background: transparent;
  color: inherit;
  font: inherit;
  text-align: left;
}
.report-page__row--clickable:not(:disabled) {
  cursor: pointer;
}
.report-page__row--clickable:not(:disabled):hover {
  background: #f7fbf4;
}
.report-page__row--clickable:disabled {
  cursor: default;
  opacity: 0.7;
}
.report-page__row-main {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}
.report-page__row-title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.report-page__muted {
  color: var(--app-color-text-muted);
  font-size: 12px;
}
.report-page__summary {
  margin: 0 0 4px;
  color: var(--app-color-text);
}

@media (max-width: 640px) {
  .report-page__overview {
    grid-template-columns: 1fr;
  }

  .report-page__overview > div {
    min-height: 72px;
  }

  .report-page__row {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
