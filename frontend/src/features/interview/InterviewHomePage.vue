<template>
  <div class="interview-home">
    <AppPageHeader
      title="复试训练"
      description="选择一道复试题，录制你的作答，AI 将从逻辑、完整性、表达、专业性四个维度生成分析报告"
    />

    <!-- 题库：subject / category 筛选 + 开始训练 -->
    <AppSectionCard title="训练题库">
      <template #actions>
        <div class="interview-home__filters">
          <el-select
            v-model="subjectFilter"
            placeholder="全部科目"
            clearable
            size="small"
            class="interview-home__filter"
            data-test="subject-filter"
            @change="handleFilterChange"
          >
            <el-option v-for="item in subjectOptions" :key="item" :label="item" :value="item" />
          </el-select>
          <el-select
            v-model="categoryFilter"
            placeholder="全部类别"
            clearable
            size="small"
            class="interview-home__filter"
            data-test="category-filter"
            @change="handleFilterChange"
          >
            <el-option v-for="item in categoryOptions" :key="item" :label="item" :value="item" />
          </el-select>
          <el-button size="small" :loading="questionsLoading" @click="loadQuestions">刷新</el-button>
        </div>
      </template>

      <AppAsyncState
        :loading="questionsLoading && !questions.length"
        :error="questionsError"
        :empty="!questions.length"
        empty-title="暂无符合条件的题目"
        empty-description="换个筛选条件，或稍后再来看看"
        @retry="loadQuestions"
      >
        <el-table :data="questions" size="default" class="interview-home__table">
          <el-table-column prop="content" label="题目" min-width="280" show-overflow-tooltip />
          <el-table-column prop="subject" label="科目" width="110" />
          <el-table-column prop="category" label="类别" width="130" />
          <el-table-column label="难度" width="80">
            <template #default="{ row }">{{ row.difficulty }}</template>
          </el-table-column>
          <el-table-column label="准备 / 作答" width="120">
            <template #default="{ row }">
              {{ row.prepareSeconds }}s / {{ row.answerSeconds }}s
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" fixed="right">
            <template #default="{ row }">
              <AppPermissionButton
                :permission="PERMISSIONS.INTERVIEW_CREATE"
                type="primary"
                size="small"
                :loading="creatingQuestionId === row.id"
                :disabled="creatingQuestionId !== null"
                data-test="start-training"
                @click="startTraining(row)"
              >
                开始训练
              </AppPermissionButton>
            </template>
          </el-table-column>
        </el-table>
      </AppAsyncState>
    </AppSectionCard>

    <!-- 历史会话：分页列表，行点击进会话页 -->
    <AppSectionCard title="历史会话" description="点击任意一行查看会话详情与分析报告">
      <AppAsyncState
        :loading="historyLoading && !historyItems.length"
        :error="historyError"
        :empty="!historyItems.length"
        empty-title="还没有训练记录"
        empty-description="从上方题库选一道题开始第一次复试训练吧"
        @retry="loadHistory"
      >
        <el-table
          :data="historyItems"
          size="default"
          class="interview-home__table interview-home__table--clickable"
          @row-click="openSession"
        >
          <el-table-column prop="questionContent" label="题目" min-width="260" show-overflow-tooltip />
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <AppStatusTag :type="statusTag(row.status)" :label="statusText(row.status)" />
            </template>
          </el-table-column>
          <el-table-column label="提交时间" width="180">
            <template #default="{ row }">{{ formatTime(row.submittedAt) }}</template>
          </el-table-column>
          <el-table-column label="创建时间" width="180">
            <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="90" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click.stop="openSession(row)">
                查看
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination
          v-model:current-page="historyPage"
          :page-size="historySize"
          :total="historyTotal"
          layout="total, prev, pager, next"
          class="interview-home__pagination"
          background
          @current-change="loadHistory"
        />
      </AppAsyncState>
    </AppSectionCard>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppStatusTag from '../../shared/components/AppStatusTag.vue'
import AppPermissionButton from '../../shared/components/AppPermissionButton.vue'
import { PERMISSIONS } from '../../shared/constants/permissions'
import { ApiError, createIdempotencyKey } from '../../shared/api/request'
import { createInterviewSession, fetchInterviewQuestions, fetchInterviewSessionPage } from './api'
import { interviewSessionPath } from './paths'
import {
  INTERVIEW_STATUS_TAG,
  INTERVIEW_STATUS_TEXT,
  type InterviewQuestion,
  type InterviewSessionListItem,
  type InterviewSessionStatus,
} from './types'

const router = useRouter()

// ============ 题库 ============

const questions = ref<InterviewQuestion[]>([])
const questionsLoading = ref(false)
const questionsError = ref('')
const subjectFilter = ref('')
const categoryFilter = ref('')
/** 筛选选项来自首次全量拉取，之后不随筛选结果收缩 */
const allQuestions = ref<InterviewQuestion[]>([])

const subjectOptions = computed(() => uniqueValues(allQuestions.value.map((item) => item.subject)))
const categoryOptions = computed(() => uniqueValues(allQuestions.value.map((item) => item.category)))

function uniqueValues(values: string[]): string[] {
  return Array.from(new Set(values.filter((value) => !!value)))
}

async function loadQuestions(): Promise<void> {
  questionsLoading.value = true
  questionsError.value = ''
  try {
    const data = await fetchInterviewQuestions({
      subject: subjectFilter.value || undefined,
      category: categoryFilter.value || undefined,
    })
    questions.value = data ?? []
    if (!subjectFilter.value && !categoryFilter.value) {
      allQuestions.value = questions.value
    }
  } catch (error) {
    questionsError.value = error instanceof ApiError ? error.message : '题目加载失败，请重试'
  } finally {
    questionsLoading.value = false
  }
}

function handleFilterChange(): void {
  void loadQuestions()
}

// ============ 开始训练 ============

const creatingQuestionId = ref<number | null>(null)
const createIdempotencyKeys = new Map<number, string>()

async function startTraining(question: InterviewQuestion): Promise<void> {
  if (creatingQuestionId.value !== null) return
  creatingQuestionId.value = question.id
  const idempotencyKey =
    createIdempotencyKeys.get(question.id) ?? createIdempotencyKey()
  createIdempotencyKeys.set(question.id, idempotencyKey)
  try {
    const created = await createInterviewSession(question.id, idempotencyKey)
    createIdempotencyKeys.delete(question.id)
    await router.push(interviewSessionPath(created.sessionId))
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '创建训练会话失败，请重试')
  } finally {
    creatingQuestionId.value = null
  }
}

// ============ 历史会话 ============

const historyItems = ref<InterviewSessionListItem[]>([])
const historyTotal = ref(0)
const historyPage = ref(1)
const historySize = ref(10)
const historyLoading = ref(false)
const historyError = ref('')

async function loadHistory(): Promise<void> {
  historyLoading.value = true
  historyError.value = ''
  try {
    const data = await fetchInterviewSessionPage(historyPage.value, historySize.value)
    historyItems.value = data?.items ?? []
    historyTotal.value = data?.total ?? 0
  } catch (error) {
    historyError.value = error instanceof ApiError ? error.message : '历史会话加载失败，请重试'
  } finally {
    historyLoading.value = false
  }
}

function openSession(row: InterviewSessionListItem): void {
  void router.push(interviewSessionPath(row.id))
}

// ============ 展示辅助 ============

function statusText(status: InterviewSessionStatus): string {
  return INTERVIEW_STATUS_TEXT[status] ?? status
}

function statusTag(status: InterviewSessionStatus): 'info' | 'primary' | 'warning' | 'success' | 'danger' {
  return INTERVIEW_STATUS_TAG[status] ?? 'info'
}

/** 带 +08:00 的 ISO 时间 → 'YYYY-MM-DD HH:mm:ss'（不引入日期库，直接截字符串） */
function formatTime(value: string | null | undefined): string {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 19)
}

onMounted(() => {
  void loadQuestions()
  void loadHistory()
})
</script>

<style scoped>
.interview-home {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.interview-home__filters {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

.interview-home__filter {
  width: 130px;
}

.interview-home__table {
  width: 100%;
}

.interview-home__table--clickable :deep(.el-table__row) {
  cursor: pointer;
}

.interview-home__pagination {
  margin-top: var(--app-space-4);
  justify-content: flex-end;
}

@media (max-width: 640px) {
  .interview-home__filters {
    width: 100%;
    align-items: stretch;
    flex-direction: column;
  }

  .interview-home__filter {
    width: 100%;
  }

  .interview-home__table {
    max-width: 100%;
  }

  .interview-home__pagination {
    overflow-x: auto;
    justify-content: flex-start;
  }
}
</style>
