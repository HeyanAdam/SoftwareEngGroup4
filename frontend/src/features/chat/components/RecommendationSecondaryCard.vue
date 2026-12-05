<template>
  <div
    class="rec-sec"
    :class="{ 'rec-sec--accepted': phase === 'ACCEPTED' }"
    data-test="recommendation-secondary"
  >
    <header class="rec-sec__head">
      <span class="rec-sec__tag">{{ typeLabel }}</span>
      <span class="rec-sec__time">{{ item.estimatedMinutes ?? 8 }} 分钟</span>
    </header>

    <h4 class="rec-sec__title">{{ item.title }}</h4>

    <div class="rec-sec__meta">
      <span v-if="item.knowledgePoint">{{ item.knowledgePoint.name }}</span>
      <span>{{ typeName }}</span>
      <span>{{ difficulty }}</span>
    </div>

    <button
      v-if="item.type === 'QUESTION' && phase !== 'ACCEPTED'"
      type="button"
      class="rec-sec__preview"
      data-test="preview-secondary-question"
      @click="emit('preview', item)"
    >
      先看一眼题目 →
    </button>

    <div class="rec-sec__reason">{{ item.reason }}</div>

    <div v-if="phase === 'ACCEPTED'" class="rec-sec__actions rec-sec__actions--accepted">
      <span class="rec-sec__done">✓ 已加入今日计划</span>
      <el-button size="small" type="primary" plain @click="emit('practice', item)">开始练习</el-button>
    </div>
    <div v-else class="rec-sec__actions">
      <el-button
        size="small"
        type="primary"
        plain
        :loading="phase === 'ACCEPTING'"
        :disabled="!canUpdate || phase === 'DISMISSING'"
        @click="emit('accept', item)"
      >
        加入今日计划
      </el-button>
      <el-button
        link
        size="small"
        :disabled="!canUpdate || phase === 'ACCEPTING'"
        @click="emit('dismiss', item)"
      >
        暂不需要
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { ChatRecommendation, CoachItemPhase } from '../recommendation.types'
import { difficultyLabel, recommendationTypeLabel } from '../chatCoach'

interface Props {
  item: ChatRecommendation
  phase: CoachItemPhase
  canUpdate: boolean
}

const props = defineProps<Props>()
const emit = defineEmits<{
  accept: [item: ChatRecommendation]
  dismiss: [item: ChatRecommendation]
  practice: [item: ChatRecommendation]
  preview: [item: ChatRecommendation]
}>()

const typeLabel = computed(() => recommendationTypeLabel(props.item.type))
const difficulty = computed(() => difficultyLabel(props.item.question?.difficulty ?? null))
const TYPE_NAMES: Record<string, string> = {
  SINGLE_CHOICE: '单项选择',
  MULTIPLE_CHOICE: '多项选择',
  TRUE_FALSE: '判断题',
  SHORT_ANSWER: '简答题',
  CALCULATION: '计算题',
  PROOF: '证明题',
}
const typeName = computed(() => TYPE_NAMES[props.item.question?.type ?? ''] ?? '练习题')
</script>

<style scoped>
.rec-sec {
  padding: 11px 12px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 18px;
  background: #ffffff;
  box-shadow: 0 6px 16px rgb(79 110 74 / 8%);
}

.rec-sec--accepted {
  border-color: #cfe3c1;
  background: linear-gradient(135deg, #edf7e5, #f9fdf5);
}

.rec-sec__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.rec-sec__tag {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 17px;
  color: #4e704f;
  background: #edf7e5;
}

.rec-sec__time {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

.rec-sec__title {
  margin: 7px 0 6px;
  font-size: 14px;
  line-height: 1.45;
  color: var(--el-text-color-primary);
}

.rec-sec__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-bottom: 6px;
}

.rec-sec__meta > span {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 10px;
  line-height: 16px;
  color: var(--el-text-color-regular);
  background: #f2f7ee;
}

.rec-sec__preview {
  margin: 0 0 6px;
  padding: 0;
  border: 0;
  font: inherit;
  font-size: 11px;
  color: var(--app-color-primary);
  cursor: pointer;
  background: transparent;
}

.rec-sec__reason {
  display: -webkit-box;
  overflow: hidden;
  font-size: 11px;
  line-height: 1.55;
  color: var(--el-text-color-regular);
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
}

.rec-sec__actions {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 9px;
}

.rec-sec__actions--accepted {
  justify-content: space-between;
}

.rec-sec__done {
  font-size: 11px;
  color: #2f8b64;
}
</style>
