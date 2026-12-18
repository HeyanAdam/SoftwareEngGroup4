<template>
  <div class="mock-report" data-persona-avoid>
    <AppPageHeader :title="paper?.title ?? '模考报告'" :description="description">
      <template #actions>
        <el-button size="small" @click="backHome">返回列表</el-button>
        <el-button v-if="!isScored" type="primary" size="small" @click="goTaking">去作答</el-button>
        <el-button v-else size="small" @click="goWrongBook">去错题本</el-button>
      </template>
    </AppPageHeader>

    <AppAsyncState
      :loading="loading"
      :error="errorMessage"
      :empty="!loading && !paper"
      empty-title="报告不存在"
      empty-description="请返回列表重新打开"
      @retry="load"
    >
      <div v-if="paper" class="mock-report__body">
        <el-alert
          v-if="!isScored"
          type="info"
          :closable="false"
          show-icon
          title="该试卷尚未交卷，交卷后才会生成得分与解析"
        />

        <template v-else>
          <section class="mock-report__summary">
            <div class="mock-report__score">
              <span class="mock-report__score-value">{{ report?.score ?? 0 }}</span>
              <span class="mock-report__score-total">/ {{ paper.totalScore }} 分</span>
            </div>
            <div class="mock-report__stats">
              <span>答对 {{ paper.correctCount ?? 0 }} / {{ paper.questionCount }} 题</span>
              <span v-if="durationText">用时 {{ durationText }}</span>
              <span v-if="paper.submittedAt">交卷于 {{ paper.submittedAt }}</span>
            </div>
          </section>

          <section v-if="weakPoints.length > 0" class="mock-report__weak">
            <h3 class="mock-report__subtitle">薄弱知识点</h3>
            <ul class="mock-report__weak-list">
              <li v-for="item in weakPoints" :key="item.knowledgePointId">
                <span>
                  {{ item.name ?? `知识点 ${item.knowledgePointId}` }}
                  <span class="mock-report__muted">
                    错 {{ item.wrongCount }} / {{ item.totalCount }} 题
                  </span>
                </span>
                <el-button
                  size="small"
                  link
                  type="primary"
                  :disabled="!item.deepLink"
                  @click="openDeepLink(item.deepLink)"
                >
                  去复习
                </el-button>
              </li>
            </ul>
          </section>

          <section class="mock-report__questions">
            <h3 class="mock-report__subtitle">逐题解析</h3>
            <PaperResultItem
              v-for="question in paper.questions"
              :key="question.questionId"
              :question="question"
            />
          </section>
        </template>
      </div>
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import PaperResultItem from './components/PaperResultItem.vue'
import { resolveDeepLink } from '../../shared/deeplink'
import { getMockPaper } from './api/mockExam.api'
import type { DeepLink } from '../../shared/deeplink'
import type { PaperDetail } from './types'

const route = useRoute()
const router = useRouter()

const paperId = Number(route.params.paperId)
const paper = ref<PaperDetail | null>(null)
const loading = ref(false)
const errorMessage = ref('')

const isScored = computed(() => paper.value?.status === 'SCORED')
const report = computed(() => paper.value?.report ?? null)
const weakPoints = computed(() => report.value?.weakKnowledgePoints ?? [])

const description = computed(() => {
  if (!paper.value) return '加载报告中'
  if (!isScored.value) return `${paper.value.subject} · ${paper.value.questionCount} 题 · 未交卷`
  return `${paper.value.subject} · ${paper.value.questionCount} 题 · 已判分`
})

/** 用时按开考到交卷计算，任一端缺失就不展示，避免出现负数或假数据 */
const durationText = computed(() => {
  const start = paper.value?.startedAt
  const end = paper.value?.submittedAt
  if (!start || !end) return ''
  const seconds = Math.floor((new Date(end).getTime() - new Date(start).getTime()) / 1000)
  if (!Number.isFinite(seconds) || seconds < 0) return ''
  const minutes = Math.floor(seconds / 60)
  const rest = seconds % 60
  return minutes > 0 ? `${minutes} 分 ${rest} 秒` : `${rest} 秒`
})

async function load(): Promise<void> {
  if (!Number.isInteger(paperId) || paperId <= 0) {
    errorMessage.value = '试卷编号无效'
    return
  }
  loading.value = true
  errorMessage.value = ''
  try {
    paper.value = await getMockPaper(paperId)
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : '报告加载失败'
    paper.value = null
  } finally {
    loading.value = false
  }
}

/** deepLink 交给白名单校验出口处理，前端不自行拼接知识点路径 */
function openDeepLink(link: DeepLink | null): void {
  if (!link) return
  void router.push(resolveDeepLink(link))
}

function goTaking(): void {
  void router.push(`/practice/mock/${paperId}`)
}

function backHome(): void {
  void router.push('/practice/mock')
}

function goWrongBook(): void {
  void router.push('/practice/wrong')
}

onMounted(load)
</script>

<style scoped>
.mock-report__body {
  max-width: 880px;
}
.mock-report__summary {
  display: flex;
  align-items: baseline;
  gap: 24px;
  flex-wrap: wrap;
  margin: var(--app-space-4) 0;
}
.mock-report__score-value {
  font-size: 32px;
  font-weight: 700;
}
.mock-report__score-total {
  color: var(--app-color-text-muted);
}
.mock-report__stats {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
  font-size: 13px;
  color: var(--app-color-text-muted);
}
.mock-report__subtitle {
  margin: var(--app-space-4) 0 8px;
  font-size: 14px;
}
.mock-report__weak-list {
  margin: 0;
  padding: 0;
  list-style: none;
}
.mock-report__weak-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 0;
  border-bottom: 1px solid var(--app-color-border);
}
.mock-report__muted {
  margin-left: 8px;
  font-size: 12px;
  color: var(--app-color-text-muted);
}
</style>