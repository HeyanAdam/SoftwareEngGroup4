<template>
  <article
    class="rec-spot"
    :class="{
      'rec-spot--accepted': effectivePhase === 'ACCEPTED',
      'rec-spot--busy': effectivePhase === 'ACCEPTING' || effectivePhase === 'DISMISSING',
      'rec-spot--result': effectivePhase === 'RESULT_CORRECT' || effectivePhase === 'RESULT_WRONG',
    }"
    data-test="recommendation-spotlight"
  >
    <div class="rec-spot__inner">
      <header class="rec-spot__head">
        <span class="rec-spot__type">{{ typeLabel }}</span>
        <span v-if="item.estimatedMinutes" class="rec-spot__minutes">{{ item.estimatedMinutes }} 分钟</span>
      </header>

      <h3 class="rec-spot__title">{{ item.title }}</h3>

      <div class="rec-spot__meta">
        <span v-if="item.knowledgePoint?.name" class="rec-spot__chip">{{ item.knowledgePoint.name }}</span>
        <span v-if="item.question" class="rec-spot__chip">{{ questionTypeLabel(item.question.type) }}</span>
        <span v-if="item.question" class="rec-spot__chip">
          {{ difficultyLabel(item.question.difficulty) }}
        </span>
        <span v-for="tag in item.reasonTags.slice(0, 2)" :key="tag" class="rec-spot__chip rec-spot__chip--soft">
          {{ tag }}
        </span>
      </div>

      <div class="rec-spot__reason">
        <p class="rec-spot__reason-label">为什么推荐</p>
        <p class="rec-spot__reason-text">{{ item.reason }}</p>
      </div>

      <p v-if="dueText" class="rec-spot__due">{{ dueText }}</p>

      <button
        v-if="item.question && item.status !== 'ACCEPTED'"
        type="button"
        class="rec-spot__preview"
        data-test="preview-question"
        @click="emit('preview', item)"
      >
        先看一眼题目 →
      </button>

      <template v-if="item.status === 'ACCEPTED'">
        <div class="rec-spot__accepted" data-test="recommendation-accepted">
          <span class="rec-spot__check">✓</span>
          <div>
            <p class="rec-spot__accepted-title">{{ acceptedTitle }}</p>
            <p v-if="reminderText" class="rec-spot__accepted-hint">{{ reminderText }}</p>
          </div>
        </div>
        <div
          v-if="effectivePhase === 'RESULT_CORRECT' || effectivePhase === 'RESULT_WRONG'"
          class="rec-spot__practice-result"
          :class="{ 'rec-spot__practice-result--wrong': effectivePhase === 'RESULT_WRONG' }"
          data-test="practice-result"
        >
          {{ effectivePhase === 'RESULT_CORRECT' ? '✓ 本次练习回答正确' : '本次练习需要复习' }}
        </div>
        <div class="rec-spot__actions rec-spot__actions--accepted">
          <el-button
            v-if="item.question"
            type="primary"
            size="small"
            data-test="start-practice"
            @click="emit('practice', item)"
          >
            {{ resultLabel || '开始练习' }}
          </el-button>
          <el-button size="small" plain @click="emit('open-plan')">查看学习计划</el-button>
        </div>
      </template>

      <template v-else-if="effectivePhase === 'RESULT_CORRECT' || effectivePhase === 'RESULT_WRONG'">
        <div
          class="rec-spot__practice-result"
          :class="{ 'rec-spot__practice-result--wrong': effectivePhase === 'RESULT_WRONG' }"
          data-test="practice-result"
        >
          {{ effectivePhase === 'RESULT_CORRECT' ? '✓ 本次练习回答正确' : '本次练习需要复习' }}
        </div>
        <div class="rec-spot__actions">
          <el-button type="primary" size="small" @click="emit('practice', item)">
            {{ resultLabel }}
          </el-button>
          <el-button
            size="small"
            plain
            :disabled="!canUpdate"
            @click="emit('accept', item)"
          >
            加入今日计划
          </el-button>
        </div>
      </template>

      <div v-else class="rec-spot__actions">
        <el-button
          type="primary"
          size="small"
          :loading="effectivePhase === 'ACCEPTING'"
          :disabled="!canUpdate || effectivePhase === 'DISMISSING'"
          data-test="accept-recommendation"
          @click="emit('accept', item)"
        >
          {{ effectivePhase === 'ERROR' ? '重试' : item.actionLabel || '加入今日计划' }}
        </el-button>
        <el-button
          text
          size="small"
          :disabled="!canUpdate || effectivePhase === 'ACCEPTING' || effectivePhase === 'DISMISSING'"
          data-test="dismiss-recommendation"
          @click="emit('dismiss', item)"
        >
          暂不需要
        </el-button>
      </div>
    </div>
  </article>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { ChatRecommendation, CoachItemPhase } from '../recommendation.types'
import {
  difficultyLabel,
  formatDueText,
  questionTypeLabel,
  recommendationTypeLabel,
} from '../chatCoach'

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
  'open-plan': []
}>()

const typeLabel = computed(() => recommendationTypeLabel(props.item.type))
const dueText = computed(() => formatDueText(props.item.suggestedDueAt))

/** 按任务日期给出“今日/明日”文案，避免 23:00 后落到明日却仍显示“今日” */
const dueDate = computed(() => props.item.suggestedDueAt?.slice(0, 10) ?? '')
const todayDate = computed(() =>
  new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date()),
)
const acceptedTitle = computed(() => {
  if (!dueDate.value) return '已加入今日计划'
  if (dueDate.value === todayDate.value) return '已加入今日计划'
  return '已加入明日学习计划'
})
const effectivePhase = computed<CoachItemPhase>(() =>
  props.phase === 'ACCEPTING' || props.phase === 'DISMISSING' ? props.phase : props.phase,
)
const resultLabel = computed(() => {
  if (props.phase === 'RESULT_CORRECT') return '再看一次练习'
  if (props.phase === 'RESULT_WRONG') return '重新练习'
  return ''
})

/** 截止前 30 分钟提醒文案；与后端定时提醒一致，不另算日期 */
const reminderText = computed(() => {
  const due = props.item.suggestedDueAt
  const match = due?.match(/T(\d{2}):(\d{2})/)
  if (!match) return ''
  const total = Number(match[1]) * 60 + Number(match[2]) - 30
  const hour = Math.floor(total / 60) % 24
  const minute = total % 60
  const text = `${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')}`
  const prefix = dueDate.value && dueDate.value !== todayDate.value ? '明晚' : '今晚'
  return `${prefix} ${text} 提醒`
})
</script>

<style scoped>
.rec-spot {
  padding: 1px;
  border: 1px solid var(--app-color-border);
  border-radius: 20px;
  background: #ffffff;
  box-shadow: 0 8px 22px rgb(37 57 44 / 7%);
  transition:
    transform 180ms ease,
    box-shadow 180ms ease,
    opacity 160ms ease;
}

.rec-spot:hover {
  transform: translateY(-2px);
  box-shadow: 0 14px 28px rgb(86 132 82 / 16%);
}

.rec-spot--busy,
.rec-spot--result {
  opacity: 0.85;
}

.rec-spot--accepted {
  border-color: #c9dfbb;
  background: #edf7e8;
}

.rec-spot__inner {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px;
  border-radius: 19px;
  background: #ffffff;
}

.rec-spot__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.rec-spot__type {
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 18px;
  color: var(--app-color-primary-strong);
  background: #e8f3dd;
}

.rec-spot__minutes {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

.rec-spot__title {
  margin: 0;
  font-size: 16px;
  font-weight: 650;
  line-height: 1.4;
  color: var(--el-text-color-primary);
} .rec-spot__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.rec-spot__chip {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 18px;
  color: #4e704f;
  background: #f1f9e9;
}

.rec-spot__chip--soft {
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
}

.rec-spot__reason {
  padding-top: 2px;
}

.rec-spot__reason-label {
  margin: 0 0 3px;
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

.rec-spot__reason-text {
  display: -webkit-box;
  margin: 0;
  overflow: hidden;
  font-size: 12px;
  line-height: 1.65;
  color: var(--el-text-color-regular);
  -webkit-line-clamp: 3;
  line-clamp: 3;
  -webkit-box-orient: vertical;
}

.rec-spot__due {
  margin: 0;
  font-size: 11px;
  color: #b26a00;
}

.rec-spot__preview {
  align-self: flex-start;
  padding: 0;
  border: 0;
  font: inherit;
  font-size: 11px;
  color: var(--app-color-primary);
  cursor: pointer;
  background: transparent;
}

.rec-spot__preview:hover {
  text-decoration: underline;
}

.rec-spot__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 2px;
}

.rec-spot__actions :deep(.el-button) {
  min-width: 0;
}

.rec-spot__actions--accepted {
  justify-content: flex-start;
}

.rec-spot__accepted {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 8px 10px;
  border-radius: 10px;
  background: linear-gradient(135deg, #edf7e5, #f8fcf3);
}

.rec-spot__check {
  display: grid;
  width: 22px;
  height: 22px;
  flex: none;
  place-items: center;
  border-radius: 50%;
  font-size: 12px;
  color: #fff;
  background: #22a06b;
}

.rec-spot__accepted-title {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  color: #157a52;
}

.rec-spot__accepted-hint {
  margin: 2px 0 0;
  font-size: 11px;
  color: #4b8a70;
}

.rec-spot__practice-result {
  padding: 7px 10px;
  border-radius: 9px;
  font-size: 12px;
  color: #157a52;
  background: linear-gradient(135deg, #edf7e5, #f8fcf3);
}

.rec-spot__practice-result--wrong {
  color: #b84b43;
  background: #fff4f3;
}

@media (max-width: 600px) {
  .rec-spot__actions {
    flex-wrap: wrap;
  }

  .rec-spot__actions :deep(.el-button) {
    flex: 1 1 100%;
    margin-left: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .rec-spot {
    transition: none;
  }

  .rec-spot:hover {
    transform: none;
  }
}
</style>
