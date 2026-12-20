<template>
  <div class="mock-home" data-persona-avoid>
    <AppPageHeader title="模考训练" :description="`共 ${total} 场模考`">
      <template #actions>
        <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
      </template>
    </AppPageHeader>

    <section class="mock-home__create">
      <span class="mock-home__create-title">生成新试卷</span>
      <el-select v-model="form.subject" size="small" style="width: 160px">
        <el-option v-for="item in subjectOptions" :key="item.subject" :label="item.label" :value="item.subject" />
      </el-select>
      <el-select v-model="form.questionCount" size="small" style="width: 120px">
        <el-option
          v-for="item in QUESTION_COUNT_OPTIONS"
          :key="item"
          :label="`${item} 道题`"
          :value="item"
          :disabled="availableQuestionCount > 0 && item > availableQuestionCount"
        />
      </el-select>
      <span v-if="banksLoaded && !bankLoadFailed" class="mock-home__available">
        可用 {{ availableQuestionCount }} 题
      </span>
      <el-input
        v-model="knowledgePointInput"
        size="small"
        placeholder="优先知识点 ID（可选）"
        clearable
        style="width: 200px"
      />
      <el-button
        type="primary"
        size="small"
        :loading="creating"
        :disabled="!canCreatePaper"
        @click="handleCreate"
      >
        生成并开始
      </el-button>
    </section>

    <AppAsyncState
      :loading="loading && !loaded"
      :error="errorMessage"
      :empty="loaded && rows.length === 0"
      empty-title="还没有模考记录"
      empty-description="选择学科和题量生成第一套模拟卷"
      @retry="reload"
    >
      <ul class="mock-home__list">
        <li v-for="item in rows" :key="item.paperId" class="mock-home__row">
          <div class="mock-home__row-main">
            <span class="mock-home__title">{{ item.title }}</span>
            <span class="mock-home__muted">
              {{ item.subject }} · {{ item.questionCount }} 题 · {{ statusLabel(item.status) }}
              <template v-if="item.score != null">
                · {{ item.score }} / {{ item.totalScore }} 分
              </template>
              <template v-if="item.submittedAt"> · {{ item.submittedAt }}</template>
            </span>
          </div>
          <div class="mock-home__actions">
            <el-button size="small" @click="open(item)">
              {{ item.status === 'SCORED' ? '查看报告' : '继续作答' }}
            </el-button>
          </div>
        </li>
      </ul>

      <el-pagination
        v-if="total > size"
        class="mock-home__pager"
        layout="prev, pager, next"
        :current-page="page"
        :page-size="size"
        :total="total"
        @current-change="handlePageChange"
      />
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import { createMockPaper, listMockPapers } from './api/mockExam.api'
import { fetchPracticeBanks } from '../practice/api/practice.api'
import type { PracticeBank } from '../practice/types'
import { MOCK_SUBJECTS, QUESTION_COUNT_OPTIONS } from './types'
import type { PaperListItem, PaperStatus } from './types'

const router = useRouter()

const rows = ref<PaperListItem[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const loaded = ref(false)
const creating = ref(false)
const errorMessage = ref('')
const knowledgePointInput = ref('')
const banks = ref<PracticeBank[]>([])
const banksLoaded = ref(false)
const bankLoadFailed = ref(false)

const form = reactive<{ subject: string; questionCount: number }>({
  subject: '',
  questionCount: 5,
})

const subjectOptions = computed(() => {
  if (banks.value.length) {
    return banks.value.map((bank) => ({ subject: bank.subject, label: bank.label }))
  }
  return MOCK_SUBJECTS.map((subject) => ({ subject, label: subject === 'CS408' ? '408' : subject }))
})
const availableQuestionCount = computed(
  () => banks.value.find((bank) => bank.subject === form.subject)?.total ?? 0,
)
const canCreatePaper = computed(
  () => bankLoadFailed.value
    || !banksLoaded.value
    || (!!form.subject && availableQuestionCount.value >= form.questionCount),
)

const STATUS_LABELS: Record<PaperStatus, string> = {
  CREATED: '待开始',
  ANSWERING: '答题中',
  SUBMITTED: '已提交',
  SCORED: '已判分',
}

function statusLabel(status: PaperStatus): string {
  return STATUS_LABELS[status] ?? status
}

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    const res = await listMockPapers(page.value, size)
    rows.value = res.items
    total.value = res.total
    loaded.value = true
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : '模考列表加载失败'
    rows.value = []
    loaded.value = true
  } finally {
    loading.value = false
  }
}

function reload(): void {
  page.value = 1
  void load()
}

function handlePageChange(next: number): void {
  page.value = next
  void load()
}

/** 生成成功直接进答题页；后端校验失败（题量越界、题库不足）按可读错误提示 */
async function handleCreate(): Promise<void> {
  if (creating.value) return
  if (!form.subject) {
    ElMessage.warning('请选择题库')
    return
  }
  if (!canCreatePaper.value) {
    ElMessage.warning('当前题库可用题量不足')
    return
  }
  const kpText = knowledgePointInput.value.trim()
  const knowledgePointId = kpText === '' ? undefined : Number(kpText)
  if (knowledgePointId !== undefined && (!Number.isInteger(knowledgePointId) || knowledgePointId <= 0)) {
    ElMessage.warning('优先知识点 ID 必须是正整数')
    return
  }
  creating.value = true
  try {
    const paper = await createMockPaper({
      subject: form.subject,
      questionCount: form.questionCount,
      ...(knowledgePointId !== undefined ? { knowledgePointId } : {}),
    })
    ElMessage.success('试卷已生成')
    await router.push(`/practice/mock/${paper.paperId}`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '生成失败，请稍后重试')
  } finally {
    creating.value = false
  }
}

async function loadBanks(): Promise<void> {
  bankLoadFailed.value = false
  try {
    banks.value = (await fetchPracticeBanks()) ?? []
    if (!form.subject || !banks.value.some((bank) => bank.subject === form.subject)) {
      form.subject = banks.value.find((bank) => bank.total > 0)?.subject ?? banks.value[0]?.subject ?? ''
    }
  } catch {
    bankLoadFailed.value = true
    form.subject = MOCK_SUBJECTS[0]
  } finally {
    banksLoaded.value = true
  }
}

function open(item: PaperListItem): void {
  const target =
    item.status === 'SCORED'
      ? `/practice/mock/${item.paperId}/report`
      : `/practice/mock/${item.paperId}`
  void router.push(target)
}

onMounted(() => {
  void loadBanks()
  void load()
})
</script>

<style scoped>
.mock-home__create {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: var(--app-space-4);
}
.mock-home__create-title {
  font-weight: 600;
}
.mock-home__available {
  color: var(--app-color-text-muted);
  font-size: 12px;
}
.mock-home__list {
  margin: 0;
  padding: 0;
  list-style: none;
}
.mock-home__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid var(--app-color-border);
}
.mock-home__row-main {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}
.mock-home__title {
  font-weight: 600;
}
.mock-home__muted {
  color: var(--app-color-text-muted);
  font-size: 12px;
}
.mock-home__actions {
  display: flex;
  gap: 6px;
  flex: none;
}
.mock-home__pager {
  margin-top: var(--app-space-4);
  justify-content: flex-end;
}
</style>
