<script setup lang="ts">
/**
 * 题库标签页（成员 C 文档 §12.1）
 * 说明：契约 §11.5 没有题目撤回接口，页面只提供「发布」，撤回位置留占位提示，不造假接口。
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '../../../../shared/api/request'
import {
  approveQuestion,
  listQuestions,
  publishQuestion,
  removeQuestion,
} from '../api/knowledgeAdmin.api'
import QuestionEditorDialog from './QuestionEditorDialog.vue'
import QuestionImportDialog from './QuestionImportDialog.vue'
import {
  DIFFICULTY_LABEL,
  DIFFICULTY_OPTIONS,
  QUESTION_TYPE_LABEL,
  QUESTION_TYPE_OPTIONS,
  REVIEW_STATUS_LABEL,
  REVIEW_STATUS_TONE,
  PUBLISH_STATUS_LABEL,
} from '../lib/status'
import { canRecommend, summarizeStem } from '../lib/questionRules'
import { filterQuestions, hasQuestionLocalFilters } from '../lib/filters'
import type { KnowledgePoint, Question, QuestionQuery } from '../types'

const props = defineProps<{
  subject: string
  pointOptions: KnowledgePoint[]
  canOperate: boolean
  canDelete: boolean
}>()

const list = ref<Question[]>([])
const loading = ref(false)
const error = ref<string | null>(null)
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)

const query = reactive({
  subject: '',
  keyword: '',
  knowledgePointId: '' as number | '',
  type: '' as QuestionQuery['type'],
  difficulty: '' as QuestionQuery['difficulty'],
  reviewStatus: '' as QuestionQuery['reviewStatus'],
  publishStatus: '' as QuestionQuery['publishStatus'],
})

const SUBJECT_OPTIONS = ['数学一', '数学二', '数学三']

const editorVisible = ref(false)
const importVisible = ref(false)
const editing = ref<Question | null>(null)
const readonly = ref(false)
const acting = ref(false)

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const page = await listQuestions({
      keyword: query.keyword.trim() || undefined,
      subject: query.subject || undefined,
      knowledgePointId: query.knowledgePointId,
      type: query.type,
      difficulty: query.difficulty,
      reviewStatus: query.reviewStatus,
      publishStatus: query.publishStatus,
      page_num: pageNum.value,
      page_size: pageSize.value,
    })
    // 后端只支持 subject/reviewStatus/publishStatus：其余筛选在当前页内本地生效
    list.value = filterQuestions(page.list, {
      keyword: query.keyword.trim() || undefined,
      knowledgePointId: query.knowledgePointId,
      type: query.type,
      difficulty: query.difficulty,
      reviewStatus: query.reviewStatus,
      publishStatus: query.publishStatus,
      page_num: pageNum.value,
      page_size: pageSize.value,
    })
    total.value = page.total
  } catch (err) {
    list.value = []
    total.value = 0
    error.value = err instanceof ApiError ? err.message : '题目列表加载失败'
  } finally {
    loading.value = false
  }
}

function handleSearch(): void {
  pageNum.value = 1
  void load()
}

function handleReset(): void {
  query.subject = props.subject || ''
  query.keyword = ''
  query.knowledgePointId = ''
  query.type = ''
  query.difficulty = ''
  query.reviewStatus = ''
  query.publishStatus = ''
  pageNum.value = 1
  void load()
}

watch(
  () => props.subject,
  (subject) => {
    // 切知识库时科目跟随，但用户仍可在下拉里改成全部或其他科目
    query.subject = subject || ''
    pageNum.value = 1
    void load()
  },
)
onMounted(() => {
  query.subject = props.subject || ''
  void load()
})

const reviewStatusOptions = computed(() =>
  (Object.keys(REVIEW_STATUS_LABEL) as Array<keyof typeof REVIEW_STATUS_LABEL>).map((value) => ({
    value,
    label: REVIEW_STATUS_LABEL[value],
  })),
)

const publishStatusOptions = computed(() =>
  (Object.keys(PUBLISH_STATUS_LABEL) as Array<keyof typeof PUBLISH_STATUS_LABEL>).map((value) => ({
    value,
    label: PUBLISH_STATUS_LABEL[value],
  })),
)

/** 关键词/知识点/题型/难度后端不支持，只在当前页内过滤 */
const localFilterActive = computed(() =>
  hasQuestionLocalFilters({
    keyword: query.keyword,
    knowledgePointId: query.knowledgePointId,
    type: query.type,
    difficulty: query.difficulty,
    reviewStatus: query.reviewStatus,
    publishStatus: query.publishStatus,
    page_num: pageNum.value,
    page_size: pageSize.value,
  }),
)

function handlePageChange(page: number): void {
  pageNum.value = page
  void load()
}

function handleSizeChange(size: number): void {
  pageSize.value = size
  pageNum.value = 1
  void load()
}

function openCreate(): void {
  editing.value = null
  readonly.value = false
  editorVisible.value = true
}

function openEdit(question: Question): void {
  editing.value = question
  readonly.value = false
  editorVisible.value = true
}

function openDetail(question: Question): void {
  editing.value = question
  readonly.value = true
  editorVisible.value = true
}

async function handleApprove(question: Question): Promise<void> {
  if (acting.value) return
  acting.value = true
  try {
    await approveQuestion(question.id)
    ElMessage.success('审核已通过，发布后可参与推荐')
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '审核失败')
  } finally {
    acting.value = false
  }
}

async function handlePublish(question: Question): Promise<void> {
  if (acting.value) return
  acting.value = true
  try {
    await publishQuestion(question.id)
    ElMessage.success('题目已发布，可用于推荐')
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '发布失败')
  } finally {
    acting.value = false
  }
}

async function handleRemove(question: Question): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认删除题目 ${question.questionCode}？删除后不可恢复。`,
      '删除题目',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await removeQuestion(question.id)
    ElMessage.success('题目已删除')
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '删除失败')
  }
}

function pointNames(question: Question): string[] {
  return question.knowledgePoints.map((point) => {
    const found = props.pointOptions.find((item) => item.id === point.id)
    return found?.name ?? point.name ?? `#${point.id}`
  })
}
</script>

<template>
  <div class="question-table">
    <div class="question-table__toolbar">
      <el-select v-model="query.subject" size="small" clearable placeholder="全部科目" class="question-table__select--sm">
        <el-option v-for="subject in SUBJECT_OPTIONS" :key="subject" :label="subject" :value="subject" />
      </el-select>
      <el-input
        v-model="query.keyword"
        class="question-table__keyword"
        size="small"
        placeholder="题干 / 题目编号"
        clearable
        @keyup.enter="handleSearch"
        @clear="handleSearch"
      />
      <el-select v-model="query.knowledgePointId" size="small" clearable placeholder="全部知识点" class="question-table__select">
        <el-option v-for="point in pointOptions" :key="point.id" :label="point.name" :value="point.id" />
      </el-select>
      <el-select v-model="query.type" size="small" clearable placeholder="全部题型" class="question-table__select">
        <el-option v-for="option in QUESTION_TYPE_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-select v-model="query.difficulty" size="small" clearable placeholder="全部难度" class="question-table__select--sm">
        <el-option v-for="option in DIFFICULTY_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-select v-model="query.reviewStatus" size="small" clearable placeholder="全部审核状态" class="question-table__select">
        <el-option v-for="option in reviewStatusOptions" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-select v-model="query.publishStatus" size="small" clearable placeholder="全部发布状态" class="question-table__select">
        <el-option v-for="option in publishStatusOptions" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-button size="small" type="primary" @click="handleSearch">查询</el-button>
      <el-button size="small" @click="handleReset">重置</el-button>
      <el-button v-if="canOperate" size="small" type="primary" plain @click="openCreate">新增题目</el-button>
      <el-button v-if="canOperate" size="small" @click="importVisible = true">批量导入</el-button>
      <el-button size="small" @click="load">刷新</el-button>
    </div>

    <el-alert
      v-if="localFilterActive"
      class="question-table__alert"
      type="info"
      :closable="false"
      show-icon
      title="服务端只支持科目/审核状态/发布状态：关键词、知识点、题型、难度只在当前页内筛选。"
    />

    <el-alert v-if="error" class="question-table__alert" type="error" :closable="false" show-icon :title="error">
      <el-button size="small" @click="load">重试</el-button>
    </el-alert>

    <el-table v-loading="loading" :data="list" border stripe class="question-table__table">
      <el-table-column prop="questionCode" label="题目编号" width="180" show-overflow-tooltip />
      <el-table-column label="题干摘要" min-width="240">
        <template #default="{ row }">
          <span class="question-table__stem" :title="row.stem">{{ summarizeStem(row.stem) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="知识点" min-width="150">
        <template #default="{ row }">
          <div class="question-table__points">
            <el-tag v-for="(name, index) in pointNames(row)" :key="index" size="small" type="info" disable-transitions>
              {{ name }}
            </el-tag>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="题型" width="76">
        <template #default="{ row }">{{ QUESTION_TYPE_LABEL[row.type as keyof typeof QUESTION_TYPE_LABEL] ?? row.type }}</template>
      </el-table-column>
      <el-table-column label="难度" width="64">
        <template #default="{ row }">{{ DIFFICULTY_LABEL[row.difficulty as keyof typeof DIFFICULTY_LABEL] ?? row.difficulty }}</template>
      </el-table-column>
      <el-table-column label="审核状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="REVIEW_STATUS_TONE[row.reviewStatus as keyof typeof REVIEW_STATUS_TONE] ?? 'info'" disable-transitions>
            {{ REVIEW_STATUS_LABEL[row.reviewStatus as keyof typeof REVIEW_STATUS_LABEL] ?? row.reviewStatus }}
          </el-tag>
          <el-tag v-if="canRecommend(row)" size="small" type="success" disable-transitions class="question-table__recommend">
            可用于推荐
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="发布状态" width="92">
        <template #default="{ row }">
          {{ PUBLISH_STATUS_LABEL[row.publishStatus as keyof typeof PUBLISH_STATUS_LABEL] ?? row.publishStatus }}
        </template>
      </el-table-column>
      <el-table-column label="更新时间" width="120">
        <template #default="{ row }">{{ row.updateTime ? row.updateTime.slice(0, 16).replace('T', ' ') : '—' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="190" fixed="right">
        <template #default="{ row }">
          <div class="question-table__actions">
            <el-button link type="primary" @click="openDetail(row)">查看</el-button>
            <el-button v-if="canOperate" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button
              v-if="canOperate && row.reviewStatus !== 'APPROVED'"
              link
              type="primary"
              :loading="acting"
              @click="handleApprove(row)"
            >
              审核通过
            </el-button>
            <el-button
              v-if="canOperate && row.reviewStatus === 'APPROVED' && row.publishStatus !== 'PUBLISHED'"
              link
              type="success"
              :loading="acting"
              @click="handlePublish(row)"
            >
              发布
            </el-button>
            <span v-if="row.publishStatus === 'PUBLISHED'" class="question-table__disabled" title="契约未提供题目撤回接口">
              撤回
            </span>
            <el-button v-if="canDelete" link type="danger" @click="handleRemove(row)">删除</el-button>
          </div>
        </template>
      </el-table-column>
      <template #empty>
        <div class="question-table__empty">
          <p>还没有题目</p>
          <div class="question-table__empty-actions">
            <el-button v-if="canOperate" size="small" type="primary" @click="openCreate">新增题目</el-button>
            <el-button v-if="canOperate" size="small" @click="importVisible = true">查看导入模板</el-button>
          </div>
        </div>
      </template>
    </el-table>

    <div class="question-table__pager">
      <el-pagination
        :current-page="pageNum"
        :page-size="pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
    </div>

    <QuestionEditorDialog
      v-model="editorVisible"
      :question="editing"
      :subject="subject || '数学一'"
      :point-options="pointOptions"
      :readonly="readonly"
      @saved="load"
    />
    <QuestionImportDialog v-model="importVisible" @imported="load" />
  </div>
</template>

<style scoped>
.question-table__toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.question-table__keyword {
  width: 200px;
}

.question-table__select {
  width: 140px;
}

.question-table__select--sm {
  width: 100px;
}

.question-table__alert {
  margin-bottom: 10px;
}

.question-table__table {
  width: 100%;
}

.question-table__stem {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.question-table__points {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.question-table__recommend {
  margin-top: 4px;
}

.question-table__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 2px;
}

.question-table__disabled {
  font-size: 12px;
  color: #c0c4cc;
  cursor: not-allowed;
}

.question-table__empty {
  padding: 14px 0;
  text-align: center;
  color: var(--app-color-text-muted);
}

.question-table__empty-actions {
  display: flex;
  justify-content: center;
  gap: 8px;
  margin-top: 8px;
}

.question-table__pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
  overflow-x: auto;
}
</style>
