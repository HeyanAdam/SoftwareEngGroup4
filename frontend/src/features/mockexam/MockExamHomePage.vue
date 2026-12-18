<template>
  <div class="mock-home" data-persona-avoid>
    <AppPageHeader title="模拟考试" description="按科目生成一套模拟卷，交卷后立即判分并回流错题" />

    <AppSectionCard title="生成一套模拟卷">
      <div class="mock-home__create">
        <el-select v-model="subject" placeholder="选择科目" class="mock-home__field">
          <el-option v-for="item in subjects" :key="item" :label="item" :value="item" />
        </el-select>
        <el-select v-model="questionCount" class="mock-home__count">
          <el-option v-for="count in countOptions" :key="count" :label="`${count} 题`" :value="count" />
        </el-select>
        <el-button
          type="primary"
          :loading="creating"
          :disabled="!subject || !hasPermission(PERMISSIONS.MOCK_CREATE)"
          @click="createPaper"
        >
          生成并开始考试
        </el-button>
      </div>
      <p class="mock-home__hint">
        每套试卷满分 100 分。组卷优先匹配薄弱点，并降低最近 7 天做过的题的抽取权重。
      </p>
    </AppSectionCard>

    <AppSectionCard title="我的模拟卷">
      <template #actions>
        <el-button size="small" :loading="loading" @click="loadHistory">刷新</el-button>
      </template>
      <AppAsyncState
        :loading="loading && !papers.length"
        :error="historyError"
        :empty="!loading && !papers.length"
        empty-title="还没有模拟卷"
        empty-description="选择科目和题量，生成第一套模拟卷。"
        @retry="loadHistory"
      >
        <div class="mock-home__list">
          <article v-for="paper in papers" :key="paper.paperId" class="mock-home__paper">
            <div class="mock-home__paper-main">
              <div class="mock-home__paper-title">
                <h3>{{ paper.title }}</h3>
                <el-tag size="small" :type="paper.status === 'SCORED' ? 'success' : 'warning'" effect="plain">
                  {{ paper.status === 'SCORED' ? '已判分' : '待作答' }}
                </el-tag>
              </div>
              <p>
                {{ paper.subject }} · {{ paper.questionCount }} 题
                <template v-if="paper.status === 'SCORED'">
                  · {{ formatScore(paper.score) }} / {{ formatScore(paper.totalScore) }} 分
                </template>
              </p>
            </div>
            <el-button type="primary" plain @click="openPaper(paper)">
              {{ paper.status === 'SCORED' ? '查看报告' : '继续作答' }}
            </el-button>
          </article>
        </div>
      </AppAsyncState>
    </AppSectionCard>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import { PERMISSIONS } from '../../shared/constants/permissions'
import { usePermission } from '../../shared/utils/permission'
import { fetchPracticeCatalog } from '../practice/api/practice.api'
import { createMockPaper, fetchMockPapers } from './api/mockExam.api'
import type { MockPaperSummary } from './types'

const router = useRouter()
const { hasPermission } = usePermission()
const subjects = ref<string[]>([])
const subject = ref('')
const questionCount = ref(5)
const countOptions = [5, 6, 7, 8, 9, 10]
const papers = ref<MockPaperSummary[]>([])
const loading = ref(false)
const creating = ref(false)
const historyError = ref('')

function formatScore(value: number | null): string {
  return value == null ? '—' : Number(value).toFixed(0)
}

async function loadSubjects(): Promise<void> {
  try {
    const catalog = await fetchPracticeCatalog('', 1, 50)
    subjects.value = catalog.subjects ?? []
    if (!subject.value && subjects.value.length) subject.value = subjects.value[0]
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '科目加载失败')
  }
}

async function loadHistory(): Promise<void> {
  loading.value = true
  historyError.value = ''
  try {
    papers.value = (await fetchMockPapers()).items ?? []
  } catch (error) {
    historyError.value = error instanceof Error ? error.message : '模拟卷加载失败'
    papers.value = []
  } finally {
    loading.value = false
  }
}

async function createPaper(): Promise<void> {
  if (!subject.value || creating.value) return
  creating.value = true
  try {
    const paper = await createMockPaper({
      subject: subject.value,
      questionCount: questionCount.value,
    })
    await router.push(`/practice/mock/${paper.paperId}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '组卷失败')
  } finally {
    creating.value = false
  }
}

function openPaper(paper: MockPaperSummary): void {
  const suffix = paper.status === 'SCORED' ? '/report' : ''
  void router.push(`/practice/mock/${paper.paperId}${suffix}`)
}

onMounted(() => {
  void loadSubjects()
  void loadHistory()
})
</script>

<style scoped>
.mock-home {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.mock-home__create {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.mock-home__field {
  width: min(260px, 100%);
}

.mock-home__count {
  width: 110px;
}

.mock-home__hint {
  margin: 12px 0 0;
  color: var(--app-color-text-muted);
  font-size: 12px;
  line-height: 1.65;
}

.mock-home__list {
  display: flex;
  flex-direction: column;
}

.mock-home__paper {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 0;
  border-bottom: 1px solid var(--app-color-border);
}

.mock-home__paper-title {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.mock-home__paper h3 {
  margin: 0;
  font-size: 15px;
}

.mock-home__paper p {
  margin: 6px 0 0;
  color: var(--app-color-text-muted);
  font-size: 12px;
}

@media (max-width: 600px) {
  .mock-home__create {
    align-items: stretch;
    flex-direction: column;
  }

  .mock-home__field,
  .mock-home__count {
    width: 100%;
  }

  .mock-home__paper {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
