<template>
  <div class="mock-taking" data-persona-avoid>
    <AppPageHeader :title="paper?.title || '模拟考试'" :description="`剩余 ${remainingText} · 已答 ${answeredCount}/${paper?.questions.length || 0}`">
      <template #actions>
        <el-button size="small" @click="router.push('/practice/mock')">暂时离开</el-button>
      </template>
    </AppPageHeader>

    <AppAsyncState
      :loading="loading && !paper"
      :error="loadError"
      :empty="false"
      @retry="loadPaper"
    >
      <template v-if="paper">
        <div class="mock-taking__layout">
          <section class="mock-taking__questions">
            <article
              v-for="question in paper.questions"
              :id="`mock-question-${question.questionId}`"
              :key="question.questionId"
              class="mock-taking__question"
            >
              <div class="mock-taking__question-head">
                <strong>第 {{ question.seq }} 题</strong>
                <span>{{ question.score }} 分 · {{ difficultyText(question.difficulty) }}</span>
              </div>
              <p class="mock-taking__stem">{{ question.stem }}</p>

              <el-radio-group
                v-if="question.type === 'SINGLE_CHOICE'"
                :model-value="answers[question.questionId] ?? ''"
                class="mock-taking__options"
                @update:model-value="setAnswer(question.questionId, String($event))"
              >
                <el-radio v-for="option in optionList(question.options)" :key="option.key" :value="option.key" border>
                  <strong>{{ option.key }}.</strong>&nbsp;{{ option.text }}
                </el-radio>
              </el-radio-group>

              <el-checkbox-group
                v-else-if="question.type === 'MULTIPLE_CHOICE'"
                :model-value="multiValues(question.questionId)"
                class="mock-taking__options"
                @update:model-value="setMultiAnswer(question.questionId, $event as string[])"
              >
                <el-checkbox v-for="option in optionList(question.options)" :key="option.key" :value="option.key" border>
                  <strong>{{ option.key }}.</strong>&nbsp;{{ option.text }}
                </el-checkbox>
              </el-checkbox-group>

              <el-radio-group
                v-else-if="question.type === 'TRUE_FALSE'"
                :model-value="answers[question.questionId] ?? ''"
                class="mock-taking__options"
                @update:model-value="setAnswer(question.questionId, String($event))"
              >
                <el-radio value="正确" border>正确</el-radio>
                <el-radio value="错误" border>错误</el-radio>
              </el-radio-group>

              <el-input
                v-else
                :model-value="answers[question.questionId] ?? ''"
                type="textarea"
                :autosize="{ minRows: 3, maxRows: 8 }"
                maxlength="2000"
                placeholder="填写答案"
                @update:model-value="setAnswer(question.questionId, String($event))"
              />
            </article>
          </section>

          <aside class="mock-taking__side">
            <div class="mock-taking__clock">
              <span>剩余时间</span>
              <strong>{{ remainingText }}</strong>
              <small>答案自动保存在当前浏览器</small>
            </div>
            <nav class="mock-taking__nav" aria-label="题目导航">
              <button
                v-for="question in paper.questions"
                :key="question.questionId"
                type="button"
                :class="{ 'is-answered': Boolean(answers[question.questionId]?.trim()) }"
                @click="scrollToQuestion(question.questionId)"
              >
                {{ question.seq }}
              </button>
            </nav>
            <p class="mock-taking__unanswered">还有 {{ unansweredCount }} 题未作答</p>
            <el-button type="primary" class="mock-taking__submit" :loading="submitting" @click="confirmSubmit">
              交卷并查看成绩
            </el-button>
          </aside>
        </div>
      </template>
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import { fetchMockPaper, submitMockPaper } from './api/mockExam.api'
import type { MockPaperDetail } from './types'

const route = useRoute()
const router = useRouter()
const paper = ref<MockPaperDetail | null>(null)
const answers = ref<Record<number, string>>({})
const loading = ref(false)
const submitting = ref(false)
const loadError = ref('')
const remainingSeconds = ref(60 * 60)
let timer: ReturnType<typeof setInterval> | undefined
let hydrated = false
let paperId = 0

const storageKey = computed(() => `mock-paper-answers-${paperId}`)
const startedKey = computed(() => `mock-paper-started-${paperId}`)
const answeredCount = computed(() =>
  Object.values(answers.value).filter((value) => value.trim().length > 0).length,
)
const unansweredCount = computed(() => Math.max(0, (paper.value?.questions.length ?? 0) - answeredCount.value))
const remainingText = computed(() => {
  const minutes = Math.floor(remainingSeconds.value / 60)
  const seconds = remainingSeconds.value % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
})

function difficultyText(value: string): string {
  return ({ EASY: '简单', MEDIUM: '中等', HARD: '困难' } as Record<string, string>)[value] ?? value
}

function optionList(options: Record<string, string>): Array<{ key: string; text: string }> {
  return Object.entries(options ?? {})
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([key, text]) => ({ key, text }))
}

function multiValues(questionId: number): string[] {
  return (answers.value[questionId] ?? '').split(',').filter(Boolean)
}

function setAnswer(questionId: number, value: string): void {
  answers.value = { ...answers.value, [questionId]: value }
}

function setMultiAnswer(questionId: number, values: string[]): void {
  setAnswer(questionId, [...values].sort().join(','))
}

function restoreProgress(): void {
  try {
    const saved = localStorage.getItem(storageKey.value)
    if (saved) answers.value = JSON.parse(saved) as Record<number, string>
    let startedAt = Number(localStorage.getItem(startedKey.value))
    if (!Number.isFinite(startedAt) || startedAt <= 0) {
      startedAt = Date.now()
      localStorage.setItem(startedKey.value, String(startedAt))
    }
    remainingSeconds.value = Math.max(0, 60 * 60 - Math.floor((Date.now() - startedAt) / 1000))
  } catch {
    answers.value = {}
  } finally {
    hydrated = true
  }
}

async function loadPaper(): Promise<void> {
  const id = Number(route.params.paperId)
  if (!Number.isInteger(id) || id <= 0) {
    loadError.value = '模拟卷编号无效'
    return
  }
  paperId = id
  loading.value = true
  loadError.value = ''
  try {
    paper.value = await fetchMockPaper(id)
    if (paper.value.status === 'SCORED') {
      await router.replace(`/practice/mock/${id}/report`)
      return
    }
    hydrated = false
    restoreProgress()
    startTimer()
  } catch (error) {
    loadError.value = error instanceof Error ? error.message : '模拟卷加载失败'
  } finally {
    loading.value = false
  }
}

function startTimer(): void {
  if (timer) clearInterval(timer)
  tick()
  timer = setInterval(tick, 1000)
}

function tick(): void {
  if (remainingSeconds.value <= 0) {
    if (timer) {
      clearInterval(timer)
      timer = undefined
    }
    if (paper.value && !submitting.value) void submitPaper(true)
    return
  }
  remainingSeconds.value -= 1
}

function scrollToQuestion(questionId: number): void {
  document.getElementById(`mock-question-${questionId}`)?.scrollIntoView({
    behavior: 'smooth',
    block: 'start',
  })
}

async function confirmSubmit(): Promise<void> {
  const message = unansweredCount.value
    ? `还有 ${unansweredCount.value} 题未作答，确认交卷？未作答题目按零分处理。`
    : '确认提交本场模拟考试？提交后不能修改答案。'
  try {
    await ElMessageBox.confirm(message, '确认交卷', {
      confirmButtonText: '交卷',
      cancelButtonText: '继续检查',
      type: unansweredCount.value ? 'warning' : 'info',
    })
  } catch {
    return
  }
  await submitPaper(false)
}

async function submitPaper(autoSubmitted: boolean): Promise<void> {
  if (!paper.value || submitting.value) return
  submitting.value = true
  try {
    const payload = paper.value.questions.map((question) => ({
      questionId: question.questionId,
      answer: answers.value[question.questionId]?.trim() ?? '',
    }))
    await submitMockPaper(paper.value.paperId, payload)
    localStorage.removeItem(storageKey.value)
    localStorage.removeItem(startedKey.value)
    if (autoSubmitted) ElMessage.warning('考试时间到，系统已自动交卷')
    await router.replace(`/practice/mock/${paper.value.paperId}/report`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '交卷失败，请重试')
  } finally {
    submitting.value = false
  }
}

watch(
  answers,
  (value) => {
    if (!hydrated) return
    try {
      localStorage.setItem(storageKey.value, JSON.stringify(value))
    } catch {
      // 浏览器禁用存储时仍可作答，只失去刷新恢复能力
    }
  },
  { deep: true },
)

onMounted(loadPaper)
onBeforeUnmount(() => {
  if (timer) clearInterval(timer)
})
</script>

<style scoped>
.mock-taking__layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 220px;
  gap: 16px;
  align-items: start;
}

.mock-taking__questions {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 12px;
}

.mock-taking__question,
.mock-taking__side {
  padding: 18px;
  border: 1px solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: #fff;
}

.mock-taking__question-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  color: var(--app-color-text-muted);
  font-size: 12px;
}

.mock-taking__question-head strong {
  color: var(--app-color-text);
  font-size: 14px;
}

.mock-taking__stem {
  margin: 14px 0;
  line-height: 1.8;
}

.mock-taking__options {
  display: flex;
  align-items: stretch;
  flex-direction: column;
  gap: 8px;
}

.mock-taking__options :deep(.el-radio),
.mock-taking__options :deep(.el-checkbox) {
  width: 100%;
  height: auto;
  min-height: 46px;
  margin: 0;
  padding: 9px 12px;
  white-space: normal;
  line-height: 1.55;
}

.mock-taking__side {
  position: sticky;
  top: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.mock-taking__clock span,
.mock-taking__clock small {
  display: block;
  color: var(--app-color-text-muted);
  font-size: 12px;
}

.mock-taking__clock strong {
  display: block;
  margin: 4px 0;
  font-size: 28px;
  font-variant-numeric: tabular-nums;
  color: var(--app-color-primary-strong);
}

.mock-taking__nav {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 6px;
}

.mock-taking__nav button {
  aspect-ratio: 1;
  border: 1px solid var(--app-color-border);
  border-radius: 9px;
  color: var(--app-color-text-secondary);
  background: #fff;
  cursor: pointer;
}

.mock-taking__nav button.is-answered {
  border-color: var(--app-color-primary);
  color: #fff;
  background: var(--app-color-primary);
}

.mock-taking__unanswered {
  margin: 0;
  color: var(--app-color-text-muted);
  font-size: 12px;
}

.mock-taking__submit {
  width: 100%;
}

@media (max-width: 900px) {
  .mock-taking__layout {
    grid-template-columns: 1fr;
  }

  .mock-taking__side {
    position: static;
    order: -1;
  }

  .mock-taking__nav {
    grid-template-columns: repeat(10, minmax(30px, 1fr));
  }
}

@media (max-width: 600px) {
  .mock-taking__question,
  .mock-taking__side {
    padding: 14px;
  }

  .mock-taking__nav {
    grid-template-columns: repeat(5, 1fr);
  }
}
</style>
