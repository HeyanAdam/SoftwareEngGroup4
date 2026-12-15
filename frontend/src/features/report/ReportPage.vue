<template>
  <div class="report-page" data-persona-avoid>
    <AppPageHeader title="报告" description="知识点掌握度与本周学习诊断">
      <template #actions>
        <el-button size="small" :loading="loadingMastery" @click="loadMastery">刷新</el-button>
      </template>
    </AppPageHeader>

    <!-- 掌握度：无数据时空说明，不画全 0 雷达 -->
    <AppSectionCard title="知识点掌握度">
      <AppAsyncState
        :loading="loadingMastery && !masteryLoaded"
        :error="masteryError"
        :empty="masteryLoaded && masteryItems.length === 0"
        empty-title="暂无掌握度数据"
        @retry="loadMastery"
      >
        <MasteryRadarChart :items="masteryItems" />
        <ul class="report-page__list">
          <li v-for="item in sortedItems" :key="item.knowledgePointId" class="report-page__row">
            <span>{{ item.name }}</span>
            <span class="report-page__muted">
              {{ item.subject }} · {{ percent(item.masteryScore) }} · {{ item.weaknessLabel }}
            </span>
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
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import { fetchWeeklyReport } from '../studyplan/api/studyplan.api'
import type { WeeklyStudyReportSummary } from '../studyplan/types'
import { fetchKnowledgeStates } from './api/knowledgeState.api'
import MasteryRadarChart from './components/MasteryRadarChart.vue'
import type { KnowledgeStateItem } from './types'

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

/** 按薄弱优先排序：掌握度升序，服务端已给标签与分数，前端只排序展示 */
const sortedItems = computed(() =>
  [...masteryItems.value].sort((a, b) => a.masteryScore - b.masteryScore),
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

onMounted(() => {
  void loadMastery()
  void loadWeekly()
})
</script>

<style scoped>
.report-page__list {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
}
.report-page__row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
  border-bottom: 1px solid var(--app-color-border);
}
.report-page__muted {
  color: var(--app-color-text-muted);
  font-size: 12px;
}
.report-page__summary {
  margin: 0 0 4px;
  color: var(--app-color-text);
}
</style>
