<template>
  <div class="practice-question">
    <AppPageHeader :title="questionTitle" description="提交后即时判分，答错会自动加入错题本">
      <template #actions>
        <el-button size="small" @click="router.push('/practice')">退出练习</el-button>
      </template>
    </AppPageHeader>

    <AppSectionCard :title="questionCardTitle">
      <AppAsyncState
        :loading="loading && !question"
        :error="loadError"
        :empty="false"
        @retry="loadQuestion"
      >
        <template v-if="question">
          <div class="practice-question__meta">
            <el-tag v-for="point in question.knowledgePoints" :key="point.id" size="small" effect="plain">
              {{ point.name }}
            </el-tag>
          </div>
          <p class="practice-question__stem">{{ question.stem }}</p>

          <div v-if="!result" class="practice-question__answer">
            <el-radio-group
              v-if="question.type === 'SINGLE_CHOICE'"
              v-model="singleAnswer"
              class="practice-question__options"
            >
              <el-radio v-for="option in optionList" :key="option.key" :value="option.key" border>
                <strong>{{ option.key }}.</strong>&nbsp;{{ option.text }}
              </el-radio>
            </el-radio-group>

            <el-checkbox-group
              v-else-if="question.type === 'MULTIPLE_CHOICE'"
              v-model="multipleAnswers"
              class="practice-question__options"
            >
              <el-checkbox v-for="option in optionList" :key="option.key" :value="option.key" border>
                <strong>{{ option.key }}.</strong>&nbsp;{{ option.text }}
              </el-checkbox>
            </el-checkbox-group>

            <el-radio-group
              v-else-if="question.type === 'TRUE_FALSE'"
              v-model="trueFalseAnswer"
              class="practice-question__options"
            >
              <el-radio value="正确" border>正确</el-radio>
              <el-radio value="错误" border>错误</el-radio>
            </el-radio-group>

            <el-input
              v-else
              v-model="textAnswer"
              type="textarea"
              :autosize="{ minRows: 4, maxRows: 10 }"
              maxlength="2000"
              show-word-limit
              placeholder="写下你的答案或解题步骤"
            />

            <p v-if="attemptError" class="practice-question__error">{{ attemptError }}</p>
            <div class="practice-question__actions">
              <el-button
                type="primary"
                :loading="submitting"
                :disabled="!answerText || loading"
                data-test="submit-practice"
                @click="submitAnswer"
              >
                提交答案
              </el-button>
            </div>
          </div>

          <section
            v-else
            class="practice-question__result"
            :class="{ 'practice-question__result--wrong': !result.correct }"
          >
            <h3>{{ result.correct ? '回答正确' : '这道题需要再巩固' }}</h3>
            <p><strong>正确答案：</strong>{{ result.correctAnswer }}</p>
            <p v-if="!result.correct"><strong>你的答案：</strong>{{ answerText }}</p>
            <p v-if="result.explanation" class="practice-question__explanation">
              {{ result.explanation }}
            </p>
            <p v-if="result.knowledgePointState" class="practice-question__mastery">
              知识点掌握度 {{ Math.round(result.knowledgePointState.masteryScore * 100) }}% ·
              {{ result.knowledgePointState.weaknessLabel }}
            </p>
            <div class="practice-question__actions">
              <el-button type="primary" :loading="submitting" @click="continuePractice">
                {{ continueLabel }}
              </el-button>
              <el-button v-if="!result.correct" @click="router.push('/practice/wrong')">
                查看错题本
              </el-button>
            </div>

            <div
              v-if="!result.correct"
              class="practice-question__recommendation"
              data-test="wrong-recommendation"
            >
              <div class="practice-question__recommendation-head">
                <el-tag type="danger" effect="plain" size="small">错题强化</el-tag>
                <strong>根据这道错题，从题库为你推荐</strong>
              </div>

              <p v-if="recommendationLoading" class="practice-question__recommendation-note">
                正在从已发布题库筛选同知识点备选题…
              </p>
              <p v-else-if="recommendationError" class="practice-question__recommendation-note">
                {{ recommendationError }}
              </p>
              <template v-else-if="wrongRecommendations.length">
                <article
                  v-for="item in wrongRecommendations"
                  :key="item.id"
                  class="practice-question__recommendation-item"
                >
                  <div class="practice-question__recommendation-title">{{ item.title }}</div>
                  <p class="practice-question__recommendation-note">{{ item.reason }}</p>
                  <p v-if="item.question?.stemPreview" class="practice-question__recommendation-stem">
                    {{ item.question.stemPreview }}
                  </p>
                  <div class="practice-question__recommendation-foot">
                    <div class="practice-question__recommendation-tags">
                      <el-tag
                        v-for="tag in item.reasonTags.slice(0, 3)"
                        :key="tag"
                        size="small"
                        effect="plain"
                      >
                        {{ tag }}
                      </el-tag>
                    </div>
                    <el-button
                      type="primary"
                      size="small"
                      data-test="practice-wrong-recommendation"
                      @click="openRecommendedQuestion(item)"
                    >
                      做这道推荐题
                    </el-button>
                  </div>
                </article>
              </template>
              <p v-else class="practice-question__recommendation-note">
                当前题库暂无该知识点的其他已发布备选题，已为你保留在错题本中。
              </p>
            </div>
          </section>
        </template>
      </AppAsyncState>
    </AppSectionCard>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import { RECOMMENDATION_REALTIME_EVENT } from '../../shared/realtime/recommendationEvents'
import { fetchRealtimeRecommendations } from '../chat/recommendation.api'
import type { ChatRecommendation } from '../chat/recommendation.types'
import {
  fetchPracticeBank,
  fetchPracticeQuestion,
  startPracticeAttempt,
  submitPracticeAttempt,
} from './api/practice.api'
import type { PracticeBank, PracticeQuestion, SubmitPracticeResult } from './types'

const route = useRoute()
const router = useRouter()
const question = ref<PracticeQuestion | null>(null)
const bank = ref<PracticeBank | null>(null)
const attemptId = ref<number | null>(null)
const result = ref<SubmitPracticeResult | null>(null)
const loading = ref(false)
const submitting = ref(false)
const loadError = ref('')
const attemptError = ref('')
const singleAnswer = ref('')
const multipleAnswers = ref<string[]>([])
const trueFalseAnswer = ref('')
const textAnswer = ref('')
const wrongRecommendations = ref<ChatRecommendation[]>([])
const recommendationLoading = ref(false)
const recommendationError = ref('')
let recommendationRequestSeq = 0
const subject = computed(() => String(route.query.subject ?? ''))

const questionTitle = computed(() => {
  if (bank.value?.label) return `${bank.value.label}练习`
  const point = question.value?.knowledgePoints?.[0]?.name
  return point ? `练习 · ${point}` : '题目练习'
})

const questionCardTitle = computed(() => {
  if (!question.value) return '题目'
  const number = bank.value
    ? Math.max(1, result.value ? bank.value.answered : bank.value.answered + 1)
    : 1
  return `第 ${number} 题 · ${difficultyText(question.value.difficulty)}`
})

const continueLabel = computed(() =>
  bank.value && !bank.value.nextQuestionId ? '完成练习' : '下一题',
)

const optionList = computed(() =>
  Object.entries(question.value?.options ?? {})
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([key, text]) => ({ key, text })),
)

const answerText = computed(() => {
  if (!question.value) return ''
  if (question.value.type === 'SINGLE_CHOICE') return singleAnswer.value.trim()
  if (question.value.type === 'MULTIPLE_CHOICE') return [...multipleAnswers.value].sort().join(',')
  if (question.value.type === 'TRUE_FALSE') return trueFalseAnswer.value.trim()
  return textAnswer.value.trim()
})

function difficultyText(value: string): string {
  return ({ EASY: '简单', MEDIUM: '中等', HARD: '困难' } as Record<string, string>)[value] ?? value
}

function resetAnswer(): void {
  singleAnswer.value = ''
  multipleAnswers.value = []
  trueFalseAnswer.value = ''
  textAnswer.value = ''
  result.value = null
  attemptError.value = ''
  wrongRecommendations.value = []
  recommendationError.value = ''
  recommendationLoading.value = false
  recommendationRequestSeq += 1
}

async function loadQuestion(): Promise<void> {
  const id = Number(route.params.questionId)
  loading.value = true
  loadError.value = ''
  resetAnswer()
  attemptId.value = null
  if (!Number.isInteger(id) || id <= 0) {
    loadError.value = '题目编号无效'
    loading.value = false
    return
  }
  try {
    question.value = await fetchPracticeQuestion(id)
    try {
      const recommendationId = Number(route.query.recommendationId)
      attemptId.value = (await startPracticeAttempt(
        id,
        Number.isInteger(recommendationId) && recommendationId > 0 ? recommendationId : null,
      )).attemptId
    } catch (error) {
      attemptError.value = error instanceof Error ? error.message : '答题记录创建失败'
    }
  } catch (error) {
    question.value = null
    loadError.value = error instanceof Error ? error.message : '题目加载失败'
  } finally {
    loading.value = false
  }
}

async function refreshBank(): Promise<void> {
  if (!subject.value) {
    bank.value = null
    return
  }
  try {
    bank.value = await fetchPracticeBank(subject.value)
  } catch {
    // 题库进度失败不阻塞当前题作答；点下一题时会再次读取。
    bank.value = null
  }
}

async function loadWrongRecommendations(): Promise<void> {
  if (!result.value || result.value.correct) return
  const requestSeq = ++recommendationRequestSeq
  recommendationLoading.value = true
  recommendationError.value = ''
  try {
    const response = await fetchRealtimeRecommendations(3)
    if (requestSeq !== recommendationRequestSeq) return
    const currentPointId = result.value.knowledgePointState?.knowledgePointId
      ?? question.value?.knowledgePoints?.[0]?.id
      ?? null
    wrongRecommendations.value = response.items
      .filter((item) =>
        item.status === 'ACTIVE'
        && item.question
        && (currentPointId === null || item.knowledgePoint?.id === currentPointId),
      )
      .slice(0, 2)
  } catch (error) {
    if (requestSeq !== recommendationRequestSeq) return
    recommendationError.value = error instanceof Error
      ? error.message
      : '错题推荐加载失败，请稍后刷新重试'
  } finally {
    if (requestSeq === recommendationRequestSeq) {
      recommendationLoading.value = false
    }
  }
}

async function openRecommendedQuestion(item: ChatRecommendation): Promise<void> {
  if (!item.question?.id) return
  const query: Record<string, string> = { recommendationId: String(item.id) }
  if (subject.value) query.subject = subject.value
  await router.replace({
    name: 'PracticeQuestion',
    params: { questionId: item.question.id },
    query,
  })
}

function handleRecommendationUpdated(event: Event): void {
  const detail = (event as CustomEvent<{ type?: string }>).detail
  if (detail?.type === 'recommendation.updated' && result.value && !result.value.correct) {
    void loadWrongRecommendations()
  }
}

async function continuePractice(): Promise<void> {
  if (!subject.value) {
    await router.push('/practice')
    return
  }
  await refreshBank()
  if (bank.value?.nextQuestionId) {
    await router.replace({
      name: 'PracticeQuestion',
      params: { questionId: bank.value.nextQuestionId },
      query: { subject: subject.value },
    })
    return
  }
  await router.push({ name: 'PracticeBank', params: { subject: subject.value } })
}

async function submitAnswer(): Promise<void> {
  const answer = answerText.value
  if (!answer || submitting.value || !question.value) return
  submitting.value = true
  attemptError.value = ''
  try {
    if (!attemptId.value) {
      attemptId.value = (await startPracticeAttempt(question.value.id)).attemptId
    }
    result.value = await submitPracticeAttempt(attemptId.value, answer)
    if (result.value.correct) {
      await refreshBank()
    } else {
      await Promise.all([refreshBank(), loadWrongRecommendations()])
    }
  } catch (error) {
    attemptError.value = error instanceof Error ? error.message : '提交失败，请重试'
  } finally {
    submitting.value = false
  }
}

watch(
  () => route.params.questionId,
  () => {
    void loadQuestion()
    void refreshBank()
  },
  { immediate: true },
)

onMounted(() => window.addEventListener(
  RECOMMENDATION_REALTIME_EVENT,
  handleRecommendationUpdated,
))
onBeforeUnmount(() => window.removeEventListener(
  RECOMMENDATION_REALTIME_EVENT,
  handleRecommendationUpdated,
))
</script>

<style scoped>
.practice-question__meta,
.practice-question__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.practice-question__stem {
  margin: 14px 0 20px;
  font-size: clamp(16px, 2vw, 19px);
  line-height: 1.8;
}

.practice-question__options {
  display: flex;
  align-items: stretch;
  flex-direction: column;
  gap: 10px;
}

.practice-question__options :deep(.el-radio),
.practice-question__options :deep(.el-checkbox) {
  width: 100%;
  height: auto;
  min-height: 48px;
  margin: 0;
  padding: 10px 14px;
  white-space: normal;
  line-height: 1.55;
}

.practice-question__actions {
  margin-top: 18px;
}

.practice-question__error {
  margin: 12px 0 0;
  color: var(--el-color-danger);
}

.practice-question__result {
  padding: 18px;
  border: 1px solid color-mix(in srgb, var(--el-color-success) 35%, #fff);
  border-radius: var(--app-radius-lg);
  background: color-mix(in srgb, var(--el-color-success-light-9) 65%, #fff);
}

.practice-question__result--wrong {
  border-color: color-mix(in srgb, var(--el-color-danger) 35%, #fff);
  background: color-mix(in srgb, var(--el-color-danger-light-9) 65%, #fff);
}

.practice-question__result h3 {
  margin: 0 0 12px;
}

.practice-question__explanation,
.practice-question__mastery {
  line-height: 1.75;
}

.practice-question__recommendation {
  margin-top: 18px;
  padding: 16px;
  border: 1px solid color-mix(in srgb, var(--el-color-primary) 28%, #fff);
  border-radius: var(--app-radius-lg);
  background: var(--el-color-white);
}

.practice-question__recommendation-head,
.practice-question__recommendation-foot,
.practice-question__recommendation-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.practice-question__recommendation-item {
  margin-top: 12px;
  padding: 13px;
  border: 1px solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: color-mix(in srgb, var(--el-color-primary-light-9) 55%, #fff);
}

.practice-question__recommendation-title {
  color: var(--app-color-text);
  font-weight: 650;
}

.practice-question__recommendation-note,
.practice-question__recommendation-stem {
  margin: 8px 0;
  line-height: 1.65;
}

.practice-question__recommendation-note {
  color: var(--app-color-text-muted);
  font-size: 13px;
}

.practice-question__recommendation-stem {
  color: var(--app-color-text);
  font-size: 14px;
}

.practice-question__recommendation-foot {
  justify-content: space-between;
  margin-top: 10px;
}

@media (max-width: 600px) {
  .practice-question__options :deep(.el-radio),
  .practice-question__options :deep(.el-checkbox) {
    min-height: 52px;
  }

  .practice-question__recommendation-foot {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
