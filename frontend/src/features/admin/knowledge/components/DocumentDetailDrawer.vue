<script setup lang="ts">
/**
 * 文档详情抽屉（成员 C 文档 §11）
 * 全文/时间线在契约里没有定义字段：接口没给就显示「服务端未返回」，不拼凑内容。
 */
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '../../../../shared/api/request'
import {
  createKnowledgePoint,
  getDocument,
  listChunks,
  listKnowledgePoints,
  publishDocument,
  reparseDocument,
  unpublishDocument,
  updateDocumentKnowledgePoints,
} from '../api/knowledgeAdmin.api'
import DocumentStatusTag from './DocumentStatusTag.vue'
import {
  DOC_TYPE_LABEL,
  AUTHORITY_LABEL,
  formatFileSize,
  formatTime,
} from '../lib/status'
import { findKnowledgePoint, flattenTree, isValidKnowledgePointCode } from '../lib/tree'
import type { DocumentChunk, KnowledgeDocument, KnowledgePoint } from '../types'

const props = defineProps<{
  modelValue: boolean
  docId: number | null
  canOperate: boolean
  canDelete: boolean
}>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'changed'): void
  (event: 'remove', docId: number): void
}>()

const loading = ref(false)
const error = ref<string | null>(null)
const documentDetail = ref<KnowledgeDocument | null>(null)
const chunks = ref<DocumentChunk[]>([])
const chunkError = ref<string | null>(null)
const chunkLoading = ref(false)
const pointIds = ref<number[]>([])
const savingPoints = ref(false)
const acting = ref(false)

/** 抽屉里可选的父节点路径，让下拉能区分同名知识点 */
const flatPoints = ref<KnowledgePoint[]>([])
const pointLoading = ref(false)
const pointError = ref<string | null>(null)
const creating = ref(false)
const newPoint = reactive({ code: '', name: '' })

function buildPointPath(point: KnowledgePoint): string {
  return `${point.name}（${point.code}）`
}

function chunkPointName(chunk: DocumentChunk): string {
  if (chunk.knowledgePointName) return chunk.knowledgePointName
  if (chunk.knowledgePointId === null) return '未绑定'
  return findKnowledgePoint(flatPoints.value, chunk.knowledgePointId)?.name ?? `#${chunk.knowledgePointId}`
}

/** 绑定下拉只认文档自己的科目：后端拒绝跨科目绑定，按文档科目拉才不会空 */
async function loadPointOptions(subject: string): Promise<void> {
  pointLoading.value = true
  pointError.value = null
  try {
    flatPoints.value = flattenTree(await listKnowledgePoints({ subject, tree: true }))
  } catch (err) {
    flatPoints.value = []
    pointError.value = err instanceof ApiError ? err.message : '知识点加载失败'
  } finally {
    pointLoading.value = false
  }
}

async function loadDetail(): Promise<void> {
  if (props.docId === null) return
  loading.value = true
  error.value = null
  chunkError.value = null
  try {
    const detail = await getDocument(props.docId)
    documentDetail.value = detail
    pointIds.value = detail.knowledgePoints.map((point) => point.id)
    await loadPointOptions(detail.subject)
  } catch (err) {
    documentDetail.value = null
    error.value = err instanceof ApiError ? err.message : '文档详情加载失败'
  } finally {
    loading.value = false
  }
  void loadChunks()
}

async function loadChunks(): Promise<void> {
  if (props.docId === null) return
  chunkLoading.value = true
  chunkError.value = null
  try {
    const page = await listChunks(props.docId)
    chunks.value = page.list
  } catch (err) {
    chunks.value = []
    chunkError.value = err instanceof ApiError ? err.message : '切片列表加载失败'
  } finally {
    chunkLoading.value = false
  }
}

watch(
  () => [props.modelValue, props.docId] as const,
  ([visible]) => {
    if (!visible) return
    flatPoints.value = []
    pointError.value = null
    newPoint.code = ''
    newPoint.name = ''
    chunks.value = []
    documentDetail.value = null
    void loadDetail()
  },
  { immediate: true },
)

async function handleCreatePoint(): Promise<void> {
  const subject = documentDetail.value?.subject
  if (!subject || creating.value) return
  const code = newPoint.code.trim()
  const name = newPoint.name.trim()
  if (!name) {
    ElMessage.warning('知识点名称必填')
    return
  }
  if (!isValidKnowledgePointCode(code)) {
    ElMessage.warning('稳定 ID 需为 KP_<科目>_<模块>_<3位数字>，数学一用 KP_MATH1_<CALC|LINALG|PROB>_<3位>')
    return
  }
  creating.value = true
  try {
    const created = await createKnowledgePoint({
      code,
      subject,
      parentId: null,
      name,
      aliases: [],
      description: '',
      difficulty: 'MEDIUM',
      sort: 10,
    })
    newPoint.code = ''
    newPoint.name = ''
    await loadPointOptions(subject)
    if (!pointIds.value.includes(created.id)) {
      pointIds.value = [...pointIds.value, created.id]
    }
    ElMessage.success('知识点已创建并选中，点「保存绑定」后生效')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '知识点创建失败')
  } finally {
    creating.value = false
  }
}

async function saveKnowledgePoints(): Promise<void> {
  if (props.docId === null || savingPoints.value) return
  if (!pointIds.value.length) {
    ElMessage.warning('至少保留一个主知识点，否则文档无法发布')
    return
  }
  savingPoints.value = true
  try {
    const updated = await updateDocumentKnowledgePoints(props.docId, pointIds.value)
    documentDetail.value = updated
    ElMessage.success('知识点绑定已更新，文档会重新解析；发布前需重新通过检索测试')
    emit('changed')
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '绑定更新失败')
  } finally {
    savingPoints.value = false
  }
}

async function handlePublish(): Promise<void> {
  if (props.docId === null || acting.value) return
  acting.value = true
  try {
    const updated = await publishDocument(props.docId)
    documentDetail.value = updated
    ElMessage.success('文档已发布，学生端可检索')
    emit('changed')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '发布失败')
  } finally {
    acting.value = false
  }
}

async function handleUnpublish(): Promise<void> {
  if (props.docId === null || acting.value) return
  acting.value = true
  try {
    const updated = await unpublishDocument(props.docId)
    documentDetail.value = updated
    ElMessage.success('文档已撤回，不再参与学生检索')
    emit('changed')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '撤回失败')
  } finally {
    acting.value = false
  }
}

async function handleReparse(): Promise<void> {
  if (props.docId === null || acting.value) return
  acting.value = true
  try {
    // 后端 reparse 返回 R<Void>：只确认“已提交”，随后重新拉详情看最新状态
    await reparseDocument(props.docId)
    chunks.value = []
    ElMessage.success('已提交重新解析，旧切片与向量将清理')
    emit('changed')
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '重新解析失败')
  } finally {
    acting.value = false
  }
}
</script>

<template>
  <el-drawer
    :model-value="modelValue"
    title="文档详情"
    size="760px"
    destroy-on-close
    @update:model-value="(value: boolean) => emit('update:modelValue', value)"
  >
    <div v-loading="loading" class="doc-detail">
      <el-alert
        v-if="error"
        type="error"
        :closable="false"
        show-icon
        :title="error"
      >
        <el-button size="small" @click="loadDetail">重试</el-button>
      </el-alert>

      <template v-if="documentDetail">
        <div class="doc-detail__head">
          <h4 class="doc-detail__name" :title="documentDetail.originalFilename">
            {{ documentDetail.originalFilename }}
          </h4>
          <div class="doc-detail__tags">
            <DocumentStatusTag :status="documentDetail.status" />
            <DocumentStatusTag :status="documentDetail.publishStatus" mode="publish" />
          </div>
        </div>

        <el-descriptions :column="2" border size="small" class="doc-detail__desc">
          <el-descriptions-item label="文档类型">
            {{ DOC_TYPE_LABEL[documentDetail.docType] ?? documentDetail.docType }}
          </el-descriptions-item>
          <el-descriptions-item label="科目">{{ documentDetail.subject }}</el-descriptions-item>
          <el-descriptions-item label="文件大小">{{ formatFileSize(documentDetail.fileSize) }}</el-descriptions-item>
          <el-descriptions-item label="切片数">{{ documentDetail.chunkCount }}</el-descriptions-item>
          <el-descriptions-item label="来源名称">{{ documentDetail.sourceName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="权威级别">
            {{ documentDetail.authority ? AUTHORITY_LABEL[documentDetail.authority] : '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="来源链接">
            <span class="doc-detail__url">{{ documentDetail.sourceUrl || '—' }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="考试年度">{{ documentDetail.examYear ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatTime(documentDetail.createTime) }}</el-descriptions-item>
          <el-descriptions-item label="更新时间">{{ formatTime(documentDetail.updateTime) }}</el-descriptions-item>
        </el-descriptions>

        <section class="doc-detail__section">
          <h5 class="doc-detail__section-title">绑定的知识点</h5>
          <el-alert
            v-if="pointError"
            class="doc-detail__point-alert"
            type="error"
            :closable="false"
            show-icon
            :title="pointError"
          >
            <el-button size="small" @click="loadPointOptions(documentDetail.subject)">重试</el-button>
          </el-alert>
          <el-alert
            v-else-if="!pointLoading && !flatPoints.length"
            class="doc-detail__point-alert"
            type="warning"
            :closable="false"
            show-icon
            :title="`科目「${documentDetail.subject}」还没有知识点，文档无法绑定，也就无法发布。可在下方直接新建，或到「知识点」页新增。`"
          />
          <div class="doc-detail__points">
            <el-select
              v-model="pointIds"
              v-loading="pointLoading"
              multiple
              filterable
              collapse-tags
              :disabled="!canOperate"
              class="doc-detail__point-select"
              placeholder="至少一个主知识点"
            >
              <el-option
                v-for="point in flatPoints"
                :key="point.id"
                :label="buildPointPath(point)"
                :value="point.id"
              />
            </el-select>
            <el-button
              v-if="canOperate"
              type="primary"
              size="small"
              :loading="savingPoints"
              @click="saveKnowledgePoints"
            >
              保存绑定
            </el-button>
          </div>
          <div v-if="canOperate" class="doc-detail__point-create">
            <el-input
              v-model="newPoint.name"
              size="small"
              maxlength="128"
              placeholder="新知识点名称"
              class="doc-detail__point-input"
            />
            <el-input
              v-model="newPoint.code"
              size="small"
              maxlength="64"
              placeholder="稳定 ID，如 KP_DS_LINEAR_001"
              class="doc-detail__point-input"
            />
            <el-button size="small" :loading="creating" @click="handleCreatePoint">
              新建知识点
            </el-button>
          </div>
        </section>

        <section v-if="documentDetail.errorMsg" class="doc-detail__section">
          <h5 class="doc-detail__section-title">错误详情</h5>
          <p class="doc-detail__error">{{ documentDetail.errorMsg }}</p>
        </section>

        <section class="doc-detail__section">
          <h5 class="doc-detail__section-title">处理时间线</h5>
          <el-timeline v-if="documentDetail.timeline && documentDetail.timeline.length">
            <el-timeline-item
              v-for="(item, index) in documentDetail.timeline"
              :key="index"
              :timestamp="formatTime(item.time)"
            >
              <DocumentStatusTag :status="item.stage" />
              <span v-if="item.message" class="doc-detail__timeline-msg">{{ item.message }}</span>
            </el-timeline-item>
          </el-timeline>
          <p v-else class="doc-detail__muted">服务端未返回处理时间线（契约未定义该字段）。</p>
        </section>

        <section class="doc-detail__section">
          <h5 class="doc-detail__section-title">解析全文</h5>
          <pre v-if="documentDetail.fullText" class="doc-detail__fulltext">{{ documentDetail.fullText }}</pre>
          <p v-else class="doc-detail__muted">服务端未返回解析全文，请在切片列表核对内容。</p>
        </section>

        <section class="doc-detail__section">
          <h5 class="doc-detail__section-title">切片列表</h5>
          <el-alert
            v-if="chunkError"
            type="error"
            :closable="false"
            show-icon
            :title="chunkError"
          >
            <el-button size="small" @click="loadChunks">重试</el-button>
          </el-alert>
          <el-table
            v-else
            v-loading="chunkLoading"
            :data="chunks"
            border
            size="small"
            class="doc-detail__chunks"
          >
            <el-table-column prop="chunkIndex" label="序号" width="58" align="right" />
            <el-table-column prop="chapter" label="章节" min-width="120">
              <template #default="{ row }">{{ row.chapter || '—' }}</template>
            </el-table-column>
            <el-table-column prop="heading" label="标题" min-width="130">
              <template #default="{ row }">{{ row.heading || '—' }}</template>
            </el-table-column>
            <el-table-column label="知识点" min-width="120">
              <template #default="{ row }">{{ chunkPointName(row) }}</template>
            </el-table-column>
            <el-table-column label="页码" width="64" align="right">
              <template #default="{ row }">{{ row.pageNo ?? '—' }}</template>
            </el-table-column>
            <el-table-column label="字符数" width="76" align="right">
              <template #default="{ row }">{{ row.content.length }}</template>
            </el-table-column>
            <el-table-column label="Milvus ID" width="92" align="right">
              <template #default="{ row }">{{ row.milvusId ?? '—' }}</template>
            </el-table-column>
            <el-table-column label="内容预览" min-width="200">
              <template #default="{ row }">
                <span class="doc-detail__preview" :title="row.content">{{ row.content }}</span>
              </template>
            </el-table-column>
            <template #empty>
              <el-empty description="暂无切片" :image-size="60" />
            </template>
          </el-table>
        </section>
      </template>
    </div>

    <template #footer>
      <div class="doc-detail__footer">
        <el-button
          v-if="canDelete && documentDetail"
          type="danger"
          plain
          size="small"
          @click="emit('remove', documentDetail.id)"
        >
          删除
        </el-button>
        <div class="doc-detail__footer-right">
          <el-button size="small" :disabled="!documentDetail" @click="loadDetail">刷新</el-button>
          <el-button
            v-if="canOperate && documentDetail"
            size="small"
            :loading="acting"
            @click="handleReparse"
          >
            重新解析
          </el-button>
          <el-button
            v-if="canOperate && documentDetail && documentDetail.publishStatus === 'PUBLISHED'"
            size="small"
            type="warning"
            :loading="acting"
            @click="handleUnpublish"
          >
            撤回
          </el-button>
          <el-button
            v-else-if="canOperate && documentDetail"
            size="small"
            type="primary"
            :loading="acting"
            @click="handlePublish"
          >
            发布
          </el-button>
        </div>
      </div>
    </template>
  </el-drawer>
</template>

<style scoped>
.doc-detail__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.doc-detail__name {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: #1f2b26;
  word-break: break-all;
}

.doc-detail__tags {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.doc-detail__desc :deep(.el-descriptions__label) {
  width: 92px;
}

.doc-detail__url {
  word-break: break-all;
}

.doc-detail__section {
  margin-top: 18px;
}

.doc-detail__section-title {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: #33443c;
}

.doc-detail__points {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  flex-wrap: wrap;
}

.doc-detail__point-alert {
  margin-bottom: 8px;
}

.doc-detail__point-create {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 8px;
}

.doc-detail__point-input {
  flex: 1 1 180px;
  min-width: 0;
}

.doc-detail__point-select {
  flex: 1 1 300px;
  min-width: 0;
}

.doc-detail__error {
  margin: 0;
  padding: 10px 12px;
  border-left: 3px solid #d98b80;
  background: #fdf3f2;
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.7;
  color: #9c5a51;
  white-space: pre-wrap;
  word-break: break-word;
}

.doc-detail__timeline-msg {
  margin-left: 8px;
  font-size: 12px;
  color: var(--app-color-text-secondary);
}

.doc-detail__muted {
  margin: 0;
  font-size: 12px;
  color: var(--app-color-text-muted);
}

.doc-detail__fulltext {
  margin: 0;
  max-height: 220px;
  overflow: auto;
  padding: 10px 12px;
  background: #f7f9f8;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.doc-detail__chunks {
  width: 100%;
}

.doc-detail__preview {
  display: block;
  max-height: 40px;
  overflow: hidden;
  font-size: 12px;
  color: #4a5b53;
  word-break: break-word;
}

.doc-detail__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.doc-detail__footer-right {
  display: flex;
  gap: 8px;
}
</style>
