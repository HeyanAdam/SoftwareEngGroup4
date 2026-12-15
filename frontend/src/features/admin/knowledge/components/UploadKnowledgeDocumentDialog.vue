<script setup lang="ts">
/**
 * 上传文档对话框（成员 C 文档 §9）
 * 关键行为：多选、逐文件进度/取消/重试、单个失败不影响其他文件、提交前本地校验。
 */
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '../../../../shared/api/request'
import { listKnowledgePoints, uploadDocument } from '../api/knowledgeAdmin.api'
import { validateUploadSelection, MAX_FILE_SIZE } from '../lib/uploadRules'
import { AUTHORITY_OPTIONS, DOC_TYPE_OPTIONS, SUBJECT_OPTIONS, formatFileSize } from '../lib/status'
import type { KnowledgePoint, UploadDocumentMeta } from '../types'

type RowStatus = 'pending' | 'uploading' | 'success' | 'failed' | 'canceled'

interface UploadRow {
  id: number
  file: File
  status: RowStatus
  progress: number
  error: string | null
  controller?: AbortController
}

const props = defineProps<{
  modelValue: boolean
  kbId: number | null
  subject: string
}>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'uploaded', count: number): void
}>()

const fileInput = ref<HTMLInputElement | null>(null)
const rows = ref<UploadRow[]>([])
const uploading = ref(false)
let rowSeq = 0

const meta = reactive({
  subject: props.subject,
  docType: 'KNOWLEDGE_CARD',
  knowledgePointIds: [] as number[],
  sourceName: '',
  sourceUrl: '',
  authority: 'TEAM_REVIEWED',
  examYear: 2027 as number | null,
  remark: '',
})

const pointOptions = ref<KnowledgePoint[]>([])
const pointLoading = ref(false)

/** 知识点必须跟所选科目一致，否则后端会判「知识点科目与文档不一致」 */
async function loadPoints(): Promise<void> {
  if (!meta.subject) {
    pointOptions.value = []
    return
  }
  pointLoading.value = true
  try {
    pointOptions.value = await listKnowledgePoints({ subject: meta.subject, tree: false })
  } catch (error) {
    pointOptions.value = []
    ElMessage.warning(error instanceof ApiError ? error.message : '知识点加载失败')
  } finally {
    pointLoading.value = false
  }
}

function handleSubjectChange(): void {
  meta.knowledgePointIds = []
  void loadPoints()
}

watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) return
    rows.value = []
    uploading.value = false
    meta.subject = props.subject
    meta.docType = 'KNOWLEDGE_CARD'
    meta.knowledgePointIds = []
    meta.sourceName = ''
    meta.sourceUrl = ''
    meta.authority = 'TEAM_REVIEWED'
    meta.examYear = 2027
    meta.remark = ''
    void loadPoints()
  },
)

function pickFiles(): void {
  fileInput.value?.click()
}

function handleFilePick(event: Event): void {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  files.forEach((file) => {
    rows.value.push({ id: ++rowSeq, file, status: 'pending', progress: 0, error: null })
  })
  input.value = ''
}

function removeRow(id: number): void {
  rows.value = rows.value.filter((row) => row.id !== id)
}

function cancelRow(row: UploadRow): void {
  if (row.status === 'uploading') {
    // 真正中断在途请求，而不是只改一个本地标记
    row.controller?.abort()
    row.status = 'canceled'
    row.error = null
    return
  }
  removeRow(row.id)
}

function retryRow(row: UploadRow): void {
  row.status = 'pending'
  row.progress = 0
  row.error = null
  void runQueue()
}

function buildMeta(): UploadDocumentMeta {
  return {
    subject: meta.subject,
    docType: meta.docType as UploadDocumentMeta['docType'],
    knowledgePointIds: [...meta.knowledgePointIds],
    sourceName: meta.sourceName.trim(),
    sourceUrl: meta.sourceUrl.trim(),
    authority: meta.authority as UploadDocumentMeta['authority'],
    examYear: meta.examYear,
    remark: meta.remark.trim(),
  }
}

function isCanceled(row: UploadRow): boolean {
  return row.status === 'canceled'
}

async function uploadOne(row: UploadRow): Promise<void> {
  if (!props.kbId) return
  row.status = 'uploading'
  row.progress = 0
  row.error = null
  row.controller = new AbortController()
  try {
    await uploadDocument(
      props.kbId,
      row.file,
      buildMeta(),
      (percent) => {
        if (row.status === 'uploading') row.progress = percent
      },
      row.controller.signal,
    )
    if (isCanceled(row)) return
    row.status = 'success'
    row.progress = 100
  } catch (error) {
    if (isCanceled(row)) return
    // 主动取消会抛 CanceledError，这里不再当失败展示
    if (row.controller?.signal.aborted) {
      row.status = 'canceled'
      return
    }
    row.status = 'failed'
    row.error = error instanceof ApiError ? error.message : '上传失败，请重试'
  } finally {
    row.controller = undefined
  }
}

/** 串行上传：避免同一知识库同时解析多个文件把后端队列打满 */
async function runQueue(): Promise<void> {
  if (uploading.value) return
  if (!props.kbId) {
    ElMessage.warning('请先选择知识库')
    return
  }

  const pending = rows.value.filter((row) => row.status === 'pending')
  if (!pending.length) return

  const validation = validateUploadSelection({
    files: rows.value.map((row) => ({ name: row.file.name, size: row.file.size })),
    knowledgePointIds: meta.knowledgePointIds,
    sourceName: meta.sourceName,
    requireKnowledgePoints: pointOptions.value.length > 0,
  })

  if (validation.errors.length) {
    ElMessage.error(validation.errors[0])
    return
  }

  // 本地就判定不合格的文件直接标失败，其余照常进入队列
  validation.rejected.forEach((rejected) => {
    const row = rows.value.find((item) => item.file.name === rejected.name)
    if (row && row.status === 'pending') {
      row.status = 'failed'
      row.error = rejected.reason
    }
  })

  uploading.value = true
  try {
    for (const row of rows.value) {
      if (row.status !== 'pending') continue
      await uploadOne(row)
    }
  } finally {
    uploading.value = false
  }

  const successCount = rows.value.filter((row) => row.status === 'success').length
  const failedCount = rows.value.filter((row) => row.status === 'failed').length
  if (successCount > 0) {
    ElMessage.success(`已提交 ${successCount} 份文档，处理状态请查看文档列表`)
    emit('uploaded', successCount)
  }
  if (failedCount > 0) {
    ElMessage.warning(`${failedCount} 份文档上传失败，可单独重试`)
  }
  if (successCount > 0 && failedCount === 0) {
    emit('update:modelValue', false)
  }
}

function statusText(row: UploadRow): string {
  if (row.status === 'pending') return '待上传'
  if (row.status === 'uploading') return `上传中 ${row.progress}%`
  if (row.status === 'success') return '已提交'
  if (row.status === 'failed') return '失败'
  return '已取消'
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="上传文档"
    width="640px"
    destroy-on-close
    @update:model-value="(value: boolean) => emit('update:modelValue', value)"
  >
    <div class="upload-dialog">
      <div class="upload-dialog__row">
        <label class="upload-dialog__label">文件</label>
        <div class="upload-dialog__files">
          <input
            ref="fileInput"
            type="file"
            multiple
            accept=".md,.txt,.pdf,.docx"
            class="upload-dialog__input"
            @change="handleFilePick"
          />
          <el-button size="small" :disabled="uploading" @click="pickFiles">选择文件（可多选）</el-button>
          <span class="upload-dialog__hint">
            支持 md / txt / pdf / docx，单文件 ≤ {{ formatFileSize(MAX_FILE_SIZE) }}
          </span>
        </div>
      </div>

      <ul v-if="rows.length" class="upload-dialog__list">
        <li v-for="row in rows" :key="row.id" class="upload-dialog__item">
          <div class="upload-dialog__item-main">
            <span class="upload-dialog__item-name" :title="row.file.name">{{ row.file.name }}</span>
            <span class="upload-dialog__item-size">{{ formatFileSize(row.file.size) }}</span>
            <el-tag
              size="small"
              disable-transitions
              :type="row.status === 'success' ? 'success' : row.status === 'failed' ? 'danger' : 'info'"
            >
              {{ statusText(row) }}
            </el-tag>
            <el-button link type="primary" :disabled="uploading && row.status === 'pending'" @click="cancelRow(row)">
              取消
            </el-button>
            <el-button v-if="row.status === 'failed'" link type="primary" @click="retryRow(row)">重试</el-button>
          </div>
          <el-progress
            v-if="row.status === 'uploading' || row.status === 'success'"
            :percentage="row.progress"
            :status="row.status === 'success' ? 'success' : undefined"
            :stroke-width="6"
          />
          <p v-if="row.error" class="upload-dialog__error">{{ row.error }}</p>
        </li>
      </ul>

      <el-form label-width="84px" class="upload-dialog__form">
        <el-form-item label="科目">
          <el-select v-model="meta.subject" class="upload-dialog__full" @change="handleSubjectChange">
            <el-option v-for="option in SUBJECT_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="文档类型">
          <el-select v-model="meta.docType" class="upload-dialog__full">
            <el-option v-for="option in DOC_TYPE_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="主要知识点" :required="pointOptions.length > 0">
          <el-select
            v-model="meta.knowledgePointIds"
            multiple
            filterable
            collapse-tags
            :loading="pointLoading"
            class="upload-dialog__full"
            :placeholder="pointOptions.length ? '可多选，至少一个' : '该科目暂无知识点'"
          >
            <el-option
              v-for="point in pointOptions"
              :key="point.id"
              :label="`${point.name}（${point.code}）`"
              :value="point.id"
            />
          </el-select>
          <p v-if="!pointLoading && !pointOptions.length" class="upload-dialog__note">
            该科目还没有知识点，可先上传；文档发布前必须绑定知识点。
          </p>
        </el-form-item>
        <el-form-item label="来源名称" required>
          <el-input v-model="meta.sourceName" maxlength="255" placeholder="如：2027 考研数学一考试大纲" />
        </el-form-item>
        <el-form-item label="来源链接">
          <el-input v-model="meta.sourceUrl" maxlength="1000" placeholder="可选，留空则不提交" />
        </el-form-item>
        <el-form-item label="权威级别">
          <el-select v-model="meta.authority" class="upload-dialog__full">
            <el-option v-for="option in AUTHORITY_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="考试年度">
          <el-input-number v-model="meta.examYear" :min="1990" :max="2100" :step="1" controls-position="right" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input
            v-model="meta.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="如：教材第 3 章，含课后题；契约未定义该字段，当前后端不会落库"
          />
        </el-form-item>
      </el-form>

      <p class="upload-dialog__tip">
        未绑定知识点的文档无法发布；上传后文档会进入解析 → 切片 → 向量化，可在「处理任务」查看状态。
      </p>
    </div>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
      <el-button type="primary" :loading="uploading" :disabled="!rows.length" @click="runQueue">
        开始上传
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.upload-dialog__row {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 10px;
}

.upload-dialog__label {
  flex: 0 0 84px;
  font-size: 14px;
  color: #606266;
  line-height: 32px;
  text-align: right;
}

.upload-dialog__files {
  flex: 1 1 auto;
  min-width: 0;
}

.upload-dialog__input {
  display: none;
}

.upload-dialog__hint {
  margin-left: 10px;
  font-size: 12px;
  color: var(--app-color-text-muted);
}

.upload-dialog__list {
  margin: 0 0 12px;
  padding: 0;
  list-style: none;
  max-height: 190px;
  overflow-y: auto;
}

.upload-dialog__item {
  padding: 8px 10px;
  margin-bottom: 6px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}

.upload-dialog__item-main {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.upload-dialog__item-name {
  flex: 1 1 160px;
  min-width: 0;
  font-size: 12px;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  word-break: break-all;
}

.upload-dialog__item-size {
  font-size: 12px;
  color: var(--app-color-text-muted);
}

.upload-dialog__error {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--app-color-danger);
  white-space: pre-wrap;
}

.upload-dialog__form {
  margin-top: 4px;
}

.upload-dialog__full {
  width: 100%;
}

.upload-dialog__note {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--app-color-text-muted);
}

.upload-dialog__tip {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--app-color-text-muted);
}
</style>
