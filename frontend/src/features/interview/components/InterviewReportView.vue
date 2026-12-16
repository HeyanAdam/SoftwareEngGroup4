<template>
  <div class="report-view">
    <!-- 总分 + 客观指标 -->
    <AppSectionCard title="总体表现">
      <div class="report-view__score">
        <div class="report-view__score-main">
          <span class="report-view__score-value">{{ totalScoreText }}</span>
          <span class="report-view__score-label">总分</span>
        </div>
        <ul class="report-view__metrics">
          <li>
            <span class="metric-value">{{ metrics.speakRate }}</span>
            <span class="metric-label">语速（字/分钟）</span>
          </li>
          <li>
            <span class="metric-value">{{ metrics.fillerCount }}</span>
            <span class="metric-label">口头禅（次）</span>
          </li>
          <li>
            <span class="metric-value">{{ metrics.longPauseCount }}</span>
            <span class="metric-label">长停顿（次）</span>
          </li>
        </ul>
      </div>
    </AppSectionCard>

    <!-- 四维分：仓库已有 echarts，用雷达图 + 进度条双呈现 -->
    <AppSectionCard title="四维得分">
      <DimensionRadar :dimensions="report.dimensions" />
    </AppSectionCard>

    <!-- 逐句反馈 -->
    <AppSectionCard title="逐句反馈" :description="`${feedback.length} 条`">
      <AppEmptyState v-if="!feedback.length" compact title="暂无逐句反馈" />
      <ul v-else class="report-view__feedback">
        <li v-for="(item, index) in feedback" :key="index" class="feedback-item">
          <div class="feedback-item__head">
            <span class="feedback-item__time">{{ formatMs(item.startMs) }} - {{ formatMs(item.endMs) }}</span>
            <AppStatusTag :type="levelTagType(item.level)" :label="item.level || '提示'" effect="plain" />
          </div>
          <p class="feedback-item__text">{{ item.text }}</p>
          <p v-if="item.issue" class="feedback-item__issue">{{ item.issue }}</p>
        </li>
      </ul>
    </AppSectionCard>

    <!-- 建议 -->
    <AppSectionCard title="改进建议">
      <AppEmptyState v-if="!suggestions.length" compact title="暂无建议" />
      <ol v-else class="report-view__suggestions">
        <li v-for="(item, index) in suggestions" :key="index">{{ item }}</li>
      </ol>
    </AppSectionCard>

    <!-- 转录全文 -->
    <AppSectionCard title="作答转录">
      <AppEmptyState v-if="!report.transcript" compact title="暂无转录文本" />
      <p v-else class="report-view__transcript">{{ report.transcript }}</p>
    </AppSectionCard>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import AppSectionCard from '../../../shared/components/AppSectionCard.vue'
import AppEmptyState from '../../../shared/components/AppEmptyState.vue'
import AppStatusTag from '../../../shared/components/AppStatusTag.vue'
import DimensionRadar from './DimensionRadar.vue'
import type { InterviewMetrics, InterviewReport, InterviewSentenceFeedback } from '../types'

const props = defineProps<{ report: InterviewReport }>()

/** 总分保留两位小数（异常值兜底为 0） */
const totalScoreText = computed(() => {
  const score = Number(props.report?.totalScore)
  return Number.isFinite(score) ? score.toFixed(2) : '0.00'
})

const metrics = computed<InterviewMetrics>(
  () =>
    props.report?.metrics ?? {
      speakRate: 0,
      fillerCount: 0,
      longPauseCount: 0,
    },
)

const feedback = computed<InterviewSentenceFeedback[]>(() => props.report?.sentenceFeedback ?? [])
const suggestions = computed<string[]>(() => props.report?.suggestions ?? [])

/** 毫秒 → mm:ss（逐句反馈的时间区间） */
function formatMs(ms: number): string {
  const safe = Number.isFinite(ms) && ms > 0 ? Math.floor(ms / 1000) : 0
  const minutes = Math.floor(safe / 60)
  const seconds = safe % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

/** level 枚举契约未固化，按常见命名不区分大小写着色 */
function levelTagType(level: string): 'danger' | 'warning' | 'info' {
  const normalized = (level ?? '').toUpperCase()
  if (['HIGH', 'ERROR', 'SEVERE', 'SERIOUS'].includes(normalized)) return 'danger'
  if (['MEDIUM', 'MIDDLE', 'WARN', 'WARNING'].includes(normalized)) return 'warning'
  return 'info'
}
</script>

<style scoped>
.report-view {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.report-view__score {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-6);
  align-items: center;
}

.report-view__score-main {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--app-space-1);
  padding: var(--app-space-4) var(--app-space-6);
  border-radius: var(--app-radius-lg);
  background: var(--app-color-surface-soft);
}

.report-view__score-value {
  font-size: var(--app-font-size-xl);
  font-weight: 700;
  color: var(--app-color-primary-strong);
}

.report-view__score-label {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.report-view__metrics {
  display: flex;
  flex: 1;
  flex-wrap: wrap;
  gap: var(--app-space-4);
  margin: 0;
  padding: 0;
  list-style: none;
}

.report-view__metrics li {
  display: flex;
  flex: 1;
  min-width: 100px;
  flex-direction: column;
  align-items: center;
  gap: var(--app-space-1);
  padding: var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-md);
}

.metric-value {
  font-size: var(--app-font-size-lg);
  font-weight: 600;
  color: var(--app-color-text);
}

.metric-label {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.report-view__feedback {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  margin: 0;
  padding: 0;
  list-style: none;
}

.feedback-item {
  padding: var(--app-space-3) var(--app-space-4);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: var(--app-color-surface);
}

.feedback-item__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-2);
}

.feedback-item__time {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
  font-variant-numeric: tabular-nums;
}

.feedback-item__text {
  margin: var(--app-space-2) 0 0;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text);
}

.feedback-item__issue {
  margin: var(--app-space-1) 0 0;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-danger);
}

.report-view__suggestions {
  margin: 0;
  padding-left: var(--app-space-6);
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text);
}

.report-view__transcript {
  margin: 0;
  font-size: var(--app-font-size-sm);
  line-height: var(--app-line-height-base);
  color: var(--app-color-text);
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
