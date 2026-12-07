<template>
  <el-dialog
    v-model="visible"
    class="practice-dialog"
    width="560px"
    :close-on-click-modal="false"
    append-to-body
    data-test="question-practice-dialog"
    @closed="handleClosed"
  >
    <template #header>
      <div class="practice-dialog__head">
        <div>
          <p class="practice-dialog__eyebrow">AI 练习</p>
          <h3 class="practice-dialog__title">{{ item?.title || '巩固练习' }}</h3>
        </div>
        <div v-if="question" class="practice-dialog__meta">
          <span v-if="pointName">{{ pointName }}</span>
          <span>{{ difficultyText }}</span>
          <span>约 {{ minutes }} 分钟</span>
        </div>
      </div>
    </template>

    <div v-loading="loading" class="practice-dialog__body">
      <div v-if="loadError && !question" class="practice-dialog__error">
        <p>{{ loadError }}</p>
        <el-button size="small" @click="loadQuestion">重试</el-button>
      </div>

      <template v-else-if="question">
        <p class="practice-dialog__stem">{{ question.stem }}</p>

        <template v-if="!result">
          <div v-if="hasOptions" class="practice-dialog__options">
            <label
              v-for="option in optionList"
              :key="option.key"
              class="practice-dialog__option"
              :class="{ 'practice-dialog__option--active': answer === option.key }"
            >
              <input v-model="answer" type="radio" :value="option.key" :disabled="submitting" />
              <span class="practice-dialog__option-key">{{ option.key }}</span>
              <span class="practice-dialog__option-text">{{ option.text }}</span>
            </label>
          </div>
          <el-input
            v-else
            v-model="answer"
            type="textarea"
            :rows="3"
            maxlength="2000"
            show-word-limit
            placeholder="写下你的答案"
            :disabled="submitting"
          />
          <p v-if="attemptError" class="practice-dialog__attempt-error">{{ attemptError }}</p>
        </template>

        <section v-else class="practice-dialog__result" :class="{ 'practice-dialog__result--wrong': !result.correct }">
          <h4 class="practice-dialog__result-title">
            {{ result.correct ? '回答正确' : '需要复习' }}
          </h4>
          <p class="practice-dialog__answer-line">
            正确答案：<strong>{{ result.correctAnswer }}</strong>
            <span v-if="!result.correct"> · 你的答案：{{ answer }}</span>
          </p>
          <p v-if="result.explanation" class="practice-dialog__explanation">{{ result.explanation }}</p>
          <p v-if="result.knowledgePointState?.weaknessLabel" class="practice-dialog__state">
            关联知识点：{{ pointName }} · 掌握度
            {{ Math.round(result.knowledgePointState.masteryScore * 100) }}% ·
            {{ result.knowledgePointState.weaknessLabel }}
          </p>
        </section>
      </template>
    </div>

    <template #footer>
      <div class="practice-dialog__footer">
        <el-button size="small" :disabled="submitting" @click="visible = false">
          {{ result ? '稍后再看' : '关闭' }}
        </el-button>
        <el-button
          v-if="!result"
          type="primary"
          size="small"
          :loading="submitting"
          :disabled="!answer.trim() || loading"
          data-test="submit-answer"
          @click="handleSubmit"
        >
          提交作答
        </el-button>
        <el-button v-else type="primary" size="small" data-test="finish-practice" @click="handleFinish">
          完成本次练习
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type { ChatRecommendation, PracticeQuestion, SubmitAttemptResult } from '../recommendation.types'
import {
  fetchPracticeQuestion,
  startQuestionAttempt,
  submitQuestionAttempt,
} from '../recommendation.api'
import { completeCoachPractice, difficultyLabel } from '../chatCoach'

interface Props {
  modelValue: boolean
  item: ChatRecommendation | null
}

const props = defineProps<Props>()
const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  completed: [result: SubmitAttemptResult]
  closed: []
}>()

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

const loading = ref(false)
const loadError = ref('')
const attemptError = ref('')
const question = ref<PracticeQuestion | null>(null)
const attemptId = ref<number | null>(null)
const answer = ref('')
const submitting = ref(false)
const result = ref<SubmitAttemptResult | null>(null)

const hasOptions = computed(() => {
  const options = question.value?.options
  return Boolean(options && Object.keys(options).length)
})
const optionList = computed(() => {
  const options = question.value?.options ?? {}
  return Object.entries(options)
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([key, text]) => ({ key, text }))
})
const pointName = computed(
  () => question.value?.knowledgePoints?.[0]?.name || props.item?.knowledgePoint?.name || '相关知识点',
)
const difficultyText = computed(() => difficultyLabel(question.value?.difficulty))
const minutes = computed(() => props.item?.estimatedMinutes ?? props.item?.question?.estimatedMinutes ?? 8)

watch(
  () => props.modelValue,
  (open) => {
    if (open) void loadQuestion()
  },
)

async function loadQuestion(): Promise<void> {
  const q = props.item?.question
  if (!q) {
    loadError.value = '这条建议没有可练习的题目'
    return
  }
  loading.value = true
  loadError.value = ''
  attemptError.value = ''
  result.value = null
  answer.value = ''
  attemptId.value = null
  question.value = null
  try {
    question.value = await fetchPracticeQuestion(q.id)
    await ensureAttempt()
  } catch (error) {
    loadError.value = error instanceof Error ? error.message : '题目加载失败，请重试'
  } finally {
    loading.value = false
  }
}

/** 开始练习：后端对同一推荐重复开始返回原 attemptId，重试不会创建第二份 */
async function ensureAttempt(): Promise<void> {
  if (attemptId.value || !question.value || !props.item) return
  try {
    const started = await startQuestionAttempt({
      questionId: question.value.id,
      recommendationId: props.item.id,
      taskId: props.item.acceptedTaskId,
    })
    attemptId.value = started.attemptId
    attemptError.value = ''
  } catch (error) {
    attemptError.value =
      error instanceof Error ? error.message : '暂时无法创建答题记录，提交时会自动重试'
  }
}

async function handleSubmit(): Promise<void> {
  if (!answer.value.trim() || submitting.value || !question.value || !props.item) return
  submitting.value = true
  try {
    if (!attemptId.value) await ensureAttempt()
    if (!attemptId.value) throw new Error(attemptError.value || '答题记录创建失败')
    const response = await submitQuestionAttempt(attemptId.value, answer.value.trim())
    result.value = response
    completeCoachPractice(response)
    emit('completed', response)
  } catch (error) {
    const message = error instanceof Error ? error.message : '提交失败，请重试'
    if (/409|重复|已提交/.test(message)) {
      ElMessage.warning('这次练习已经提交过，结果以服务端为准')
    } else {
      ElMessage.error(message)
    }
  } finally {
    submitting.value = false
  }
}

function handleFinish(): void {
  visible.value = false
}

function handleClosed(): void {
  emit('closed')
}
</script>

<style scoped>
.practice-dialog__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding-right: 26px;
}

.practice-dialog__eyebrow {
  margin: 0 0 2px;
  font-size: 11px;
  color: var(--app-color-primary);
}

.practice-dialog__title {
  margin: 0;
  font-size: 17px;
  line-height: 1.4;
}

.practice-dialog__meta {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 6px;
  max-width: 45%;
}

.practice-dialog__meta span {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 18px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  white-space: nowrap;
}

.practice-dialog__body {
  min-height: 160px;
}

.practice-dialog__error {
  padding: 16px;
  border-radius: 10px;
  text-align: center;
  background: var(--el-fill-color-light);
}

.practice-dialog__error p {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.practice-dialog__stem {
  margin: 0 0 14px;
  font-size: 14px;
  line-height: 1.8;
  color: var(--el-text-color-primary);
  white-space: pre-wrap;
}

.practice-dialog__options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.practice-dialog__option {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  cursor: pointer;
  transition:
    border-color 140ms ease,
    background 140ms ease;
}

.practice-dialog__option:hover {
  border-color: #a9c9ff;
}

.practice-dialog__option--active {
  border-color: var(--app-color-primary);
  background: #eef7e7;
}

.practice-dialog__option input {
  margin-top: 2px;
}

.practice-dialog__option-key {
  flex: none;
  font-weight: 600;
  color: var(--app-color-primary);
}

.practice-dialog__option-text {
  font-size: 13px;
  line-height: 1.6;
  color: var(--el-text-color-primary);
  white-space: pre-wrap;
}

.practice-dialog__attempt-error {
  margin: 8px 0 0;
  font-size: 11px;
  color: var(--el-color-warning);
}

.practice-dialog__result {
  padding: 14px;
  border: 1px solid #cfe3c1;
  border-radius: 12px;
  background: linear-gradient(135deg, #f0f8e9, #fbfef7);
}

.practice-dialog__result--wrong {
  border-color: #f3d2d0;
  background: #fff8f7;
}

.practice-dialog__result-title {
  margin: 0 0 8px;
  font-size: 16px;
  color: #1d8a5f;
}

.practice-dialog__result--wrong .practice-dialog__result-title {
  color: #c04a42;
}

.practice-dialog__answer-line {
  margin: 0 0 8px;
  font-size: 13px;
  color: var(--el-text-color-primary);
}

.practice-dialog__explanation {
  margin: 0 0 8px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
  white-space: pre-wrap;
}

.practice-dialog__state {
  margin: 0;
  font-size: 11px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.practice-dialog__footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

@media (max-width: 600px) {
  .practice-dialog__head {
    flex-direction: column;
  }

  .practice-dialog__meta {
    justify-content: flex-start;
    max-width: 100%;
  }

  .practice-dialog__footer :deep(.el-button) {
    flex: 1;
  }
}
</style>
