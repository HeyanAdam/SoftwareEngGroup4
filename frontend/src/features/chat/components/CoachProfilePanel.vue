<template>
  <section v-if="status" class="profile-panel" :class="`profile-panel--${tone}`" data-test="coach-profile-panel">
    <header class="profile-panel__head">
      <div>
        <p class="profile-panel__eyebrow">实时学习画像</p>
        <h3 class="profile-panel__title">
          {{ status.knowledgePoint?.name || '尚未形成知识点画像' }}
        </h3>
      </div>
      <span class="profile-panel__state">
        <i aria-hidden="true"></i>
        {{ stateLabel }}
      </span>
    </header>

    <p v-if="status.state === 'NO_PROFILE'" class="profile-panel__hint">
      {{ stateHint }}
    </p>

    <template v-else-if="status.state === 'READY' && !status.profileFresh">
      <p class="profile-panel__info">
        当前建议已根据刚才的问题生成；实时画像会在新的学习行为进入 Flink 后继续刷新。
      </p>
    </template>

    <template v-else>
      <div class="profile-panel__meta">
        <span>更新于 {{ formatProfileUpdatedAt(status.lastActiveAt) }}</span>
        <span v-if="status.profileVersion != null">画像 v{{ status.profileVersion }}</span>
        <span>7 天正确率 {{ percent(status.correctRate7d) }}</span>
      </div>

      <div class="profile-panel__metrics">
        <div class="profile-panel__metric">
          <span>掌握度</span>
          <strong>{{ percent(status.masteryScore) }}</strong>
        </div>
        <div class="profile-panel__metric">
          <span>困惑度</span>
          <strong>{{ percent(status.confusionScore) }}</strong>
        </div>
        <div class="profile-panel__metric">
          <span>近 5 分钟提问</span>
          <strong>{{ status.questionCount5m }} 次</strong>
        </div>
        <div class="profile-panel__metric">
          <span>近 30 分钟答错</span>
          <strong>{{ status.wrongCount30m }} 题</strong>
        </div>
      </div>

      <p
        v-if="!status.profileFresh && status.state === 'STALE'"
        class="profile-panel__warning"
      >
        {{ stateHint }}
      </p>

      <div v-else class="profile-panel__triggers">
        <div class="profile-panel__triggers-head">
          <span>推荐触发进度</span>
          <small>满足任意一项即触发</small>
        </div>
        <div v-for="item in triggers" :key="item.label" class="profile-panel__trigger">
          <div class="profile-panel__trigger-copy">
            <span>{{ item.label }}</span>
            <strong>{{ item.value }}</strong>
          </div>
          <div class="profile-panel__bar" aria-hidden="true">
            <span
              :class="{ 'profile-panel__bar-fill--done': item.done }"
              :style="{ width: `${item.progress}%` }"
            ></span>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { RealtimeRecommendationStatus } from '../recommendation.types'
import { formatProfileUpdatedAt } from '../chatCoach'

const props = defineProps<{ status: RealtimeRecommendationStatus }>()

const STATE_LABELS: Record<RealtimeRecommendationStatus['state'], string> = {
  READY: '推荐已就绪',
  NO_PROFILE: '等待学习行为',
  STALE: '画像待更新',
  WAITING: '等待触发',
  GENERATING: 'AI 生成中',
  NO_CANDIDATE: '暂无合适新题',
}

const stateLabel = computed(() => STATE_LABELS[props.status.state] || '画像已更新')
const tone = computed(() => {
  if (props.status.state === 'READY') return 'ready'
  if (props.status.state === 'STALE' || props.status.state === 'NO_CANDIDATE') return 'warning'
  if (props.status.state === 'GENERATING') return 'active'
  return 'idle'
})
const stateHint = computed(() => {
  switch (props.status.state) {
    case 'STALE':
      return '最近 24 小时没有新的实时画像，Flink 作业或学习事件链路可能没有运行；旧推荐不会继续展示。'
    case 'NO_PROFILE':
      return '提问或答题后，系统才会形成知识点画像并开始计算推荐触发条件。'
    case 'GENERATING':
      return '已满足触发条件且题库暂无候选，AI 正在结合最近提问补充练习，完成后会自动出现在这里。'
    case 'NO_CANDIDATE':
      return '画像已经达到触发条件，但当前没有未做过且不在冷却期的新题。'
    case 'WAITING':
      return '画像已更新，继续学习并满足任一触发条件后会自动给出推荐。'
    default:
      return '系统已根据当前画像生成可执行建议。'
  }
})

const triggers = computed(() => {
  const progress = props.status.triggerProgress
  return [
    {
      label: '近 5 分钟重复提问',
      value: `${progress.questionCount5m} / ${progress.questionCount5mTarget}`,
      progress: Math.min(100, (progress.questionCount5m / progress.questionCount5mTarget) * 100),
      done: progress.questionCount5m >= progress.questionCount5mTarget,
    },
    {
      label: '近 30 分钟答错',
      value: `${progress.wrongCount30m} / ${progress.wrongCount30mTarget}`,
      progress: Math.min(100, (progress.wrongCount30m / progress.wrongCount30mTarget) * 100),
      done: progress.wrongCount30m >= progress.wrongCount30mTarget,
    },
    {
      label: '困惑度达到阈值',
      value: `${percentValue(progress.confusionScore)} / ${percentValue(progress.confusionScoreTarget)}`,
      progress: Math.min(100, (progress.confusionScore / progress.confusionScoreTarget) * 100),
      done: progress.confusionScore >= progress.confusionScoreTarget,
    },
  ]
})

function percent(value: number | null | undefined): string {
  return `${Math.round((Number(value) || 0) * 100)}%`
}

function percentValue(value: number): string {
  return `${Math.round(value * 100)}%`
}
</script>

<style scoped>
.profile-panel {
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding: 14px;
  border: 1px solid #dce9d5;
  border-radius: 18px;
  background:
    radial-gradient(circle at 100% 0%, rgb(131 181 105 / 15%), transparent 42%),
    linear-gradient(145deg, #f7fbf3, #ffffff);
}

.profile-panel--warning {
  border-color: #f0d6a7;
  background: linear-gradient(145deg, #fff9ed, #ffffff);
}

.profile-panel--active {
  border-color: #bad9ad;
  background:
    linear-gradient(120deg, rgb(224 242 213 / 70%), transparent),
    #ffffff;
}

.profile-panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.profile-panel__eyebrow {
  margin: 0 0 2px;
  font-size: 10px;
  letter-spacing: 0.08em;
  color: var(--el-text-color-secondary);
}

.profile-panel__title {
  margin: 0;
  font-size: 15px;
  line-height: 1.4;
  color: var(--el-text-color-primary);
}

.profile-panel__state {
  display: inline-flex;
  align-items: center;
  flex: none;
  gap: 5px;
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 10px;
  color: #467144;
  background: #eaf5e2;
}

.profile-panel__state i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #55a952;
  box-shadow: 0 0 0 3px rgb(85 169 82 / 14%);
}

.profile-panel--warning .profile-panel__state {
  color: #986300;
  background: #fff0cf;
}

.profile-panel--warning .profile-panel__state i {
  background: #d88c12;
  box-shadow: 0 0 0 3px rgb(216 140 18 / 14%);
}

.profile-panel__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 9px;
  font-size: 10px;
  color: var(--el-text-color-secondary);
}

.profile-panel__metrics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 7px;
}

.profile-panel__metric {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px 9px;
  border: 1px solid rgb(118 152 103 / 14%);
  border-radius: 11px;
  background: rgb(255 255 255 / 78%);
}

.profile-panel__metric span {
  font-size: 10px;
  color: var(--el-text-color-secondary);
}

.profile-panel__metric strong {
  font-size: 14px;
  color: var(--el-text-color-primary);
}

.profile-panel__triggers {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 2px;
}

.profile-panel__triggers-head,
.profile-panel__trigger-copy {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.profile-panel__triggers-head {
  font-size: 11px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.profile-panel__triggers-head small {
  font-weight: 400;
  color: var(--el-text-color-secondary);
}

.profile-panel__trigger {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.profile-panel__trigger-copy {
  font-size: 10px;
  color: var(--el-text-color-secondary);
}

.profile-panel__trigger-copy strong {
  color: var(--el-text-color-regular);
  font-weight: 600;
}

.profile-panel__bar {
  height: 4px;
  overflow: hidden;
  border-radius: 999px;
  background: #e9eee6;
}

.profile-panel__bar > span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: #9fbe8f;
  transition: width 220ms ease;
}

.profile-panel__bar > .profile-panel__bar-fill--done {
  background: #4d9d55;
}

.profile-panel__warning,
.profile-panel__info,
.profile-panel__hint {
  margin: 0;
  padding: 9px 10px;
  border-radius: 10px;
  font-size: 11px;
  line-height: 1.6;
  color: #8a5c10;
  background: #fff5df;
}

.profile-panel__info {
  color: #426b3f;
  background: #edf6e8;
}

.profile-panel__hint {
  color: var(--el-text-color-regular);
  background: rgb(255 255 255 / 72%);
}
</style>
