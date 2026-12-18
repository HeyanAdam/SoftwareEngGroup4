<template>
  <div class="mock-taking" data-persona-avoid>
    <AppPageHeader :title="paper?.title ?? '模考答题'" :description="description">
      <template #actions>
        <el-button size="small" :disabled="submitting || confirming" @click="backHome">返回列表</el-button>
        <el-button
          type="primary"
          size="small"
          :loading="submitting || confirming"
          :disabled="confirming"
          @click="handleSubmit"
        >
          交卷
        </el-button>
      </template>
    </AppPageHeader>

    <AppAsyncState
      :loading="loading"
      :error="errorMessage"
      :empty="!loading && !paper"
      empty-title="试卷不存在"
      empty-description="请返回列表重新生成"
      @retry="load"
    >
      <div v-if="paper" class="mock-taking__body">
        <PaperQuestionCard
          v-for="question in paper.questions"
          :key="question.questionId"
          v-model="answers[question.questionId]"
          :question="question"
        />
      </div>
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import PaperQuestionCard from './components/PaperQuestionCard.vue'
import { getMockPaper, submitMockPaper } from './api/mockExam.api'
import type { PaperDetail, SubmitAnswer } from './types'

const route = useRoute()
const router = useRouter()

const paperId = Number(route.params.paperId)
const paper = ref<PaperDetail | null>(null)
const answers = reactive<Record<number, string>>({})
const loading = ref(false)
const submitting = ref(false)
/** 确认框打开期间置位，避免连点重复发起交卷 */
const confirming = ref(false)
const errorMessage = ref('')
/** 已交卷或正在提交时不再拦截离开 */
const leaveGuardActive = ref(true)

const answeredCount = computed(() =>
  Object.values(answers).filter((value) => value.trim() !== '').length,
)

const description = computed(() => {
  if (!paper.value) return '加载试卷中'
  return `共 ${paper.value.questionCount} 题 · 已作答 ${answeredCount.value} 题 · 满分 ${paper.value.totalScore}`
})

async function load(): Promise<void> {
  if (!Number.isInteger(paperId) || paperId <= 0) {
    errorMessage.value = '试卷编号无效'
    return
  }
  loading.value = true
  errorMessage.value = ''
  try {
    const detail = await getMockPaper(paperId)
    if (detail.status === 'SCORED') {
      leaveGuardActive.value = false
      await router.replace(`/practice/mock/${paperId}/report`)
      return
    }
    paper.value = detail
    for (const question of detail.questions) {
      answers[question.questionId] = question.userAnswer ?? ''
    }
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : '试卷加载失败'
    paper.value = null
  } finally {
    loading.value = false
  }
}

async function handleSubmit(): Promise<void> {
  if (submitting.value || confirming.value || !paper.value) return
  const unanswered = paper.value.questionCount - answeredCount.value
  confirming.value = true
  try {
    await ElMessageBox.confirm(
      unanswered > 0
        ? `还有 ${unanswered} 题未作答，未作答按答错计分，确定交卷吗？`
        : '交卷后不能再修改答案，确定交卷吗？',
      '确认交卷',
      { confirmButtonText: '交卷', cancelButtonText: '再检查一下', type: 'warning' },
    )
  } catch {
    confirming.value = false
    return
  }

  submitting.value = true
  try {
    const payload: SubmitAnswer[] = paper.value.questions.map((question) => ({
      questionId: question.questionId,
      answer: answers[question.questionId] ?? '',
    }))
    await submitMockPaper(paperId, payload)
    leaveGuardActive.value = false
    ElMessage.success('交卷成功')
    await router.replace(`/practice/mock/${paperId}/report`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '交卷失败，请稍后重试')
  } finally {
    submitting.value = false
    confirming.value = false
  }
}

function backHome(): void {
  void router.push('/practice/mock')
}

/** 离开页面提示：浏览器关闭/刷新与站内路由跳转都拦一次，已交卷不拦 */
function handleBeforeUnload(event: BeforeUnloadEvent): void {
  if (!leaveGuardActive.value || answeredCount.value === 0) return
  event.preventDefault()
  event.returnValue = ''
}

onBeforeRouteLeave(() => {
  if (!leaveGuardActive.value || answeredCount.value === 0) return true
  return window.confirm('试卷尚未交卷，离开后已填答案不会保存，确定离开吗？')
})

onMounted(() => {
  window.addEventListener('beforeunload', handleBeforeUnload)
  void load()
})

onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', handleBeforeUnload)
})
</script>

<style scoped>
.mock-taking__body {
  max-width: 880px;
}
</style>