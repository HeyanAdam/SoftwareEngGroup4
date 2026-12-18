<template>
  <div class="mock-report" data-persona-avoid>
    <AppPageHeader :title="report?.title || '模考报告'" description="成绩、错题和薄弱知识点分析">
      <template #actions>
        <el-button size="small" @click="router.push('/practice/mock')">返回模考列表</el-button>
      </template>
    </AppPageHeader>

    <AppAsyncState
      :loading="loading && !report"
      :error="loadError"
      :empty="false"
      @retry="loadReport"
    >
      <template v-if="report">
        <section class="mock-report__summary">
          <div class="mock-report__score">
            <span>本次得分</span>
            <strong>{{ formatScore(report.score) }}</strong>
            <small>/ {{ formatScore(report.totalScore) }}</small>
          </div>
          <div>
            <span>答对题数</span>
            <strong>{{ report.correctCount }} / {{ report.questionCount }}</strong>
          </div>
          <div>
            <span>正确率</span>
            <strong>{{ accuracy }}%</strong>
          </div>
        </section>

        <AppSectionCard title="需要补强的知识点">
          <div v-if="report.weakPoints.length" class="mock-report__weak">
            <el-tag v-for="item in report.weakPoints" :key="item.knowledgePointId" type="warning" effect="plain">
              {{ item.name }} · 错 {{ item.wrongCount }} 题
            </el-tag>
          </div>
          <p v-else class="mock-report__perfect">本次没有答错的题目。</p>
        </AppSectionCard>

        <AppSectionCard title="逐题解析">
          <el-collapse>
            <el-collapse-item
              v-for="item in report.details"
              :key="item.questionId"
              :name="item.questionId"
            >
              <template #title>
                <span class="mock-report__detail-title">
                  <el-tag size="small" :type="item.correct ? 'success' : 'danger'" effect="plain">
                    {{ item.correct ? '正确' : '错误' }}
                  </el-tag>
                  第 {{ item.seq }} 题 · {{ item.stem }}
                </span>
              </template>
              <div class="mock-report__detail">
                <p><strong>你的答案：</strong>{{ item.userAnswer || '未作答' }}</p>
                <p><strong>正确答案：</strong>{{ item.correctAnswer }}</p>
                <p v-if="item.knowledgePointName">
                  <strong>知识点：</strong>{{ item.knowledgePointName }}
                </p>
                <p><strong>解析：</strong>{{ item.explanation }}</p>
              </div>
            </el-collapse-item>
          </el-collapse>
        </AppSectionCard>
      </template>
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import { fetchMockPaperReport } from './api/mockExam.api'
import type { MockPaperReport } from './types'

const route = useRoute()
const router = useRouter()
const report = ref<MockPaperReport | null>(null)
const loading = ref(false)
const loadError = ref('')

const accuracy = computed(() => {
  if (!report.value?.questionCount) return 0
  return Math.round((report.value.correctCount / report.value.questionCount) * 100)
})

function formatScore(value: number): string {
  return Number.isInteger(Number(value)) ? String(Number(value)) : Number(value).toFixed(1)
}

async function loadReport(): Promise<void> {
  const id = Number(route.params.paperId)
  if (!Number.isInteger(id) || id <= 0) {
    loadError.value = '模拟卷编号无效'
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    report.value = await fetchMockPaperReport(id)
  } catch (error) {
    loadError.value = error instanceof Error ? error.message : '模考报告加载失败'
  } finally {
    loading.value = false
  }
}

onMounted(loadReport)
</script>

<style scoped>
.mock-report {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.mock-report__summary {
  display: grid;
  grid-template-columns: 1.3fr 1fr 1fr;
  gap: 12px;
}

.mock-report__summary > div {
  display: flex;
  min-height: 104px;
  flex-direction: column;
  justify-content: center;
  padding: 16px;
  border: 1px solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: var(--app-color-surface);
}

.mock-report__summary span {
  color: var(--app-color-text-muted);
  font-size: 12px;
}

.mock-report__summary strong {
  margin-top: 6px;
  font-size: 28px;
  color: var(--app-color-text);
}

.mock-report__score {
  background: linear-gradient(135deg, #edf7e8, #fff) !important;
}

.mock-report__score strong {
  color: var(--app-color-primary-strong);
  font-size: 40px;
}

.mock-report__score small {
  color: var(--app-color-text-muted);
}

.mock-report__weak {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.mock-report__perfect {
  margin: 0;
  color: var(--el-color-success);
}

.mock-report__detail-title {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  padding-right: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mock-report__detail p {
  margin: 8px 0;
  line-height: 1.7;
}

@media (max-width: 700px) {
  .mock-report__summary {
    grid-template-columns: 1fr;
  }

  .mock-report__detail-title {
    white-space: normal;
  }
}
</style>
