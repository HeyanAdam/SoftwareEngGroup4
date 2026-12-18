<script setup lang="ts">
/**
 * 知识库管理后台页面（/admin/knowledge）
 *
 * 单一页面状态：知识库列表、当前知识库、文档、知识点树、处理任务、标签页、筛选、加载与错误。
 * 子组件只渲染与触发事件，不各自重复请求同一份知识库数据（成员 C 文档 §5）。
 */
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppPageHeader from '../../../shared/components/AppPageHeader.vue'
import KnowledgeBaseSidebar from './components/KnowledgeBaseSidebar.vue'
import KnowledgeBaseHeader from './components/KnowledgeBaseHeader.vue'
import CreateKnowledgeBaseDialog from './components/CreateKnowledgeBaseDialog.vue'
import UploadKnowledgeDocumentDialog from './components/UploadKnowledgeDocumentDialog.vue'
import DocumentTable from './components/DocumentTable.vue'
import DocumentDetailDrawer from './components/DocumentDetailDrawer.vue'
import KnowledgePointTree from './components/KnowledgePointTree.vue'
import QuestionTable from './components/QuestionTable.vue'
import ProcessingTaskPanel from './components/ProcessingTaskPanel.vue'
import RetrievalTestPanel from './components/RetrievalTestPanel.vue'
import { ApiError } from '../../../shared/api/request'
import { useAdminAuthStore } from '../../../app/stores/adminAuth'
import {
  listDocuments,
  listKnowledgeBases,
  listKnowledgePoints,
  publishDocument,
  rebuildVectors,
  removeDocument,
  removeKnowledgeBase,
  reparseDocument,
  unpublishDocument,
} from './api/knowledgeAdmin.api'
import { createPollController, needsPolling } from './lib/polling'
import { filterDocuments, filterKnowledgeBases, hasDocumentLocalFilters } from './lib/filters'
import { DOC_TYPE_OPTIONS, PUBLISH_STATUS_LABEL, DOC_STATUS_META } from './lib/status'
import { flattenTree } from './lib/tree'
import type {
  DocProcessStatus,
  DocType,
  KnowledgeBase,
  KnowledgeDocument,
  KnowledgePoint,
  KnowledgeTab,
  ProcessingTask,
  PublishStatus,
} from './types'

const adminAuthStore = useAdminAuthStore()
const canCreate = computed(() => adminAuthStore.hasPermission('kb:create'))
const canDeleteBase = computed(() => adminAuthStore.hasPermission('kb:delete'))
const canUpload = computed(() => adminAuthStore.hasPermission('doc:upload'))
const canDeleteDoc = computed(() => adminAuthStore.hasPermission('doc:delete'))
const canRebuild = computed(() => adminAuthStore.hasPermission('admin:vector:manage'))

/* ---------------- 知识库 ---------------- */

const bases = ref<KnowledgeBase[]>([])
const baseLoading = ref(false)
const baseError = ref<string | null>(null)
const baseKeyword = ref('')
const activeKbId = ref<number | null>(null)

const activeKb = computed(() => bases.value.find((item) => item.id === activeKbId.value) ?? null)
const activeSubject = computed(() => activeKb.value?.subject ?? '数学一')

/* ---------------- 文档 ---------------- */

const documents = ref<KnowledgeDocument[]>([])
const docLoading = ref(false)
const docError = ref<string | null>(null)
const docTotal = ref(0)

const docQuery = reactive({
  keyword: '',
  status: '' as DocProcessStatus | '',
  publishStatus: '' as PublishStatus | '',
  knowledgePointId: '' as number | '',
  docType: '' as DocType | '',
  page_num: 1,
  page_size: 10,
})

/* ---------------- 知识点 ---------------- */

const pointTree = ref<KnowledgePoint[]>([])
const pointLoading = ref(false)
const pointError = ref<string | null>(null)
const flatPoints = computed(() => flattenTree(pointTree.value))

/* ---------------- 标签页与弹层 ---------------- */

const activeTab = ref<KnowledgeTab>('documents')
const createKbVisible = ref(false)
const editingBase = ref<KnowledgeBase | null>(null)
const uploadVisible = ref(false)
const detailVisible = ref(false)
const detailDocId = ref<number | null>(null)

/* ---------------- 数据加载 ---------------- */

async function loadBases(): Promise<void> {
  baseLoading.value = true
  baseError.value = null
  try {
    const page = await listKnowledgeBases({
      keyword: baseKeyword.value,
      page_num: 1,
      page_size: 50,
    })
    // 后端知识库列表只支持 page/size，关键词在这里本地过滤
    bases.value = filterKnowledgeBases(page.list, baseKeyword.value)
    if (!bases.value.length) {
      activeKbId.value = null
      documents.value = []
      docTotal.value = 0
      pointTree.value = []
      // 题库与知识点是全局内容，不依赖知识库；没有知识库时直接进入题库审核。
      activeTab.value = 'questions'
      return
    }
    const stillExists = bases.value.some((item) => item.id === activeKbId.value)
    if (!stillExists) {
      activeKbId.value = bases.value[0].id
      await loadDocuments()
      await loadPoints()
    }
  } catch (error) {
    // 失败不显示假空态：错误单独呈现，列表保持上一次结果
    baseError.value = error instanceof ApiError ? error.message : '知识库列表加载失败'
    bases.value = []
  } finally {
    baseLoading.value = false
  }
}

async function loadDocuments(): Promise<void> {
  if (activeKbId.value === null) return
  docLoading.value = true
  docError.value = null
  try {
    const page = await listDocuments(activeKbId.value, { ...docQuery })
    // 后端文档列表只有 page/size，其余筛选项只在当前页内生效（页面有提示）
    documents.value = filterDocuments(page.list, docQuery)
    docTotal.value = page.total
  } catch (error) {
    documents.value = []
    docTotal.value = 0
    docError.value = error instanceof ApiError ? error.message : '文档列表加载失败'
  } finally {
    docLoading.value = false
    syncPolling()
  }
}

async function loadPoints(): Promise<void> {
  pointLoading.value = true
  pointError.value = null
  try {
    pointTree.value = await listKnowledgePoints({ subject: activeSubject.value, tree: true })
  } catch (error) {
    pointError.value = error instanceof ApiError ? error.message : '知识点加载失败'
  } finally {
    pointLoading.value = false
  }
}

async function refreshAll(): Promise<void> {
  await loadBases()
  if (activeKbId.value !== null) {
    await Promise.all([loadDocuments(), loadPoints()])
  }
}

/* ---------------- 轮询 ---------------- */

const polling = createPollController({
  shouldContinue: () => needsPolling(documents.value),
  run: async () => {
    await loadDocumentsQuietly()
    await loadBases()
  },
})

/** 轮询专用：不切 loading 骨架，也不在失败时清空列表 */
async function loadDocumentsQuietly(): Promise<void> {
  if (activeKbId.value === null) return
  try {
    const page = await listDocuments(activeKbId.value, { ...docQuery })
    documents.value = filterDocuments(page.list, docQuery)
    docTotal.value = page.total
  } catch {
    // 轮询失败保持上一次结果，页面不闪空态
  }
}

function syncPolling(): void {
  if (needsPolling(documents.value)) {
    polling.start()
  } else {
    polling.stop()
  }
}

/* ---------------- 交互 ---------------- */

async function selectBase(id: number): Promise<void> {
  if (activeKbId.value === id) return
  activeKbId.value = id
  docQuery.page_num = 1
  docQuery.knowledgePointId = ''
  activeTab.value = 'documents'
  await Promise.all([loadDocuments(), loadPoints()])
}

function searchBases(keyword: string): void {
  baseKeyword.value = keyword
  void loadBases()
}

function openCreateBase(): void {
  editingBase.value = null
  createKbVisible.value = true
}

function openEditBase(): void {
  if (!activeKb.value) return
  editingBase.value = activeKb.value
  createKbVisible.value = true
}

async function handleBaseSaved(base: KnowledgeBase): Promise<void> {
  await loadBases()
  await selectBase(base.id)
}

async function handleRemoveBase(): Promise<void> {
  const base = activeKb.value
  if (!base) return
  try {
    const input = await ElMessageBox.prompt(
      `删除知识库会同时删除其文档与向量，且不可恢复。请输入知识库名称「${base.name}」确认。`,
      '删除知识库',
      {
        type: 'warning',
        confirmButtonText: '删除',
        cancelButtonText: '取消',
        inputPlaceholder: base.name,
        inputValidator: (value: string) => value === base.name,
        inputErrorMessage: '名称不一致，未执行删除',
      },
    )
    void input
  } catch {
    return
  }
  try {
    await removeKnowledgeBase(base.id)
    ElMessage.success('知识库已删除')
    activeKbId.value = null
    await loadBases()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '删除知识库失败')
  }
}

function openUpload(): void {
  if (!activeKb.value) {
    ElMessage.warning('请先选择知识库')
    return
  }
  uploadVisible.value = true
}

async function handleUploaded(): Promise<void> {
  await loadBases()
  await loadDocuments()
}

function openDetail(doc: KnowledgeDocument): void {
  detailDocId.value = doc.id
  detailVisible.value = true
}

async function handlePublish(doc: KnowledgeDocument): Promise<void> {
  try {
    await publishDocument(doc.id)
    ElMessage.success(`已发布 ${doc.originalFilename}`)
    await loadDocuments()
    await loadBases()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '发布失败')
  }
}

async function handleUnpublish(doc: KnowledgeDocument): Promise<void> {
  try {
    await unpublishDocument(doc.id)
    ElMessage.success(`已撤回 ${doc.originalFilename}`)
    await loadDocuments()
    await loadBases()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '撤回失败')
  }
}

async function handleReparse(doc: KnowledgeDocument): Promise<void> {
  try {
    await reparseDocument(doc.id)
    ElMessage.success(`已提交重新解析：${doc.originalFilename}`)
    await loadDocuments()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '重新解析失败')
  }
}

async function handleRemoveDocuments(targets: KnowledgeDocument[]): Promise<void> {
  if (!targets.length) return
  const title = targets.length === 1 ? `确认删除《${targets[0].originalFilename}》？` : `确认删除所选 ${targets.length} 份文档？`
  try {
    await ElMessageBox.confirm(
      `${title}\n将同时删除原文、切片和向量，操作不可恢复。`,
      '删除文档',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  let failed = 0
  for (const doc of targets) {
    try {
      await removeDocument(doc.id)
    } catch {
      failed += 1
    }
  }
  if (failed) {
    ElMessage.warning(`${failed} 份文档删除失败，请查看错误信息后重试`)
  } else {
    ElMessage.success('文档已删除')
  }
  detailVisible.value = false
  await loadDocuments()
  await loadBases()
}

async function handleRemoveFromDrawer(docId: number): Promise<void> {
  const doc = documents.value.find((item) => item.id === docId)
  await handleRemoveDocuments(doc ? [doc] : [])
}

async function handleRebuild(): Promise<void> {
  const base = activeKb.value
  if (!base) return
  try {
    await ElMessageBox.confirm(
      `确认重建“${base.name}”的全部向量？重建期间学生检索可能暂时不可用。`,
      '重建向量',
      { type: 'warning', confirmButtonText: '开始重建', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    const result = await rebuildVectors(base.id)
    ElMessage.success(`向量重建完成：本次处理 ${result.documentCount} 份文档`)
    await loadDocuments()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '重建向量失败')
  }
}

/* ---------------- 文档筛选与分页 ---------------- */

function searchDocuments(): void {
  docQuery.page_num = 1
  void loadDocuments()
}

function resetDocFilters(): void {
  docQuery.keyword = ''
  docQuery.status = ''
  docQuery.publishStatus = ''
  docQuery.knowledgePointId = ''
  docQuery.docType = ''
  docQuery.page_num = 1
  void loadDocuments()
}

function handleDocPage(page: number): void {
  docQuery.page_num = page
  void loadDocuments()
}

function handleDocSize(size: number): void {
  docQuery.page_size = size
  docQuery.page_num = 1
  void loadDocuments()
}

/* ---------------- 处理任务（由文档状态派生） ---------------- */

const tasks = computed<ProcessingTask[]>(() => {
  const processing: DocProcessStatus[] = ['UPLOADED', 'PARSING', 'SPLITTING', 'EMBEDDING', 'FAILED']
  return documents.value
    .filter((doc) => processing.includes(doc.status))
    .map((doc) => ({
      documentId: doc.id,
      documentName: doc.originalFilename,
      stage: doc.status,
      progress: null,
      retryCount: 0,
      errorMsg: doc.errorMsg,
      startTime: doc.createTime,
      updateTime: doc.updateTime,
    }))
})

const taskLoading = computed(() => docLoading.value)
const taskError = computed(() => docError.value)

/* ---------------- 知识点更新 ---------------- */

function handlePointsUpdated(tree: KnowledgePoint[]): void {
  pointTree.value = tree
  pointError.value = null
}

watch(
  () => activeKb.value?.id,
  (id) => {
    if (id === null) polling.stop()
  },
)

onMounted(() => {
  void loadBases()
})

onBeforeUnmount(() => {
  polling.dispose()
})

const docStatusOptions = (Object.keys(DOC_STATUS_META) as DocProcessStatus[]).map((value) => ({
  value,
  label: DOC_STATUS_META[value].label,
}))

const docPublishOptions = (Object.keys(PUBLISH_STATUS_LABEL) as PublishStatus[]).map((value) => ({
  value,
  label: PUBLISH_STATUS_LABEL[value],
}))
</script>

<template>
  <div class="admin-knowledge">
    <AppPageHeader
      title="知识库管理"
      description="管理知识库、文档入库与发布、知识点覆盖、题库与检索测试；字段口径以团队共同契约为准。"
    />

    <div class="admin-knowledge__workspace">
      <KnowledgeBaseSidebar
        :bases="bases"
        :active-id="activeKbId"
        :loading="baseLoading"
        :error="baseError"
        :can-create="canCreate"
        @select="selectBase"
        @search="searchBases"
        @create="openCreateBase"
        @retry="loadBases"
      />

      <div class="admin-knowledge__main">
        <KnowledgeBaseHeader
          :knowledge-base="activeKb"
          :active-tab="activeTab"
          :can-create="canCreate"
          :can-delete="canDeleteBase"
          :loading="baseLoading || docLoading"
          @change-tab="(tab) => (activeTab = tab)"
          @refresh="refreshAll"
          @create="openCreateBase"
          @edit="openEditBase"
          @remove="handleRemoveBase"
        />

        <div class="admin-knowledge__content">
          <template v-if="activeTab === 'documents'">
            <div class="admin-knowledge__toolbar">
              <el-input
                v-model="docQuery.keyword"
                class="admin-knowledge__keyword"
                size="small"
                placeholder="文件名关键词"
                clearable
                @keyup.enter="searchDocuments"
                @clear="searchDocuments"
              />
              <el-select v-model="docQuery.status" size="small" clearable placeholder="处理状态" class="admin-knowledge__select">
                <el-option v-for="option in docStatusOptions" :key="option.value" :label="option.label" :value="option.value" />
              </el-select>
              <el-select v-model="docQuery.publishStatus" size="small" clearable placeholder="发布状态" class="admin-knowledge__select">
                <el-option v-for="option in docPublishOptions" :key="option.value" :label="option.label" :value="option.value" />
              </el-select>
              <el-select v-model="docQuery.knowledgePointId" size="small" clearable placeholder="知识点" class="admin-knowledge__select">
                <el-option v-for="point in flatPoints" :key="point.id" :label="point.name" :value="point.id" />
              </el-select>
              <el-select v-model="docQuery.docType" size="small" clearable placeholder="文档类型" class="admin-knowledge__select">
                <el-option v-for="option in DOC_TYPE_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
              </el-select>
              <el-button size="small" type="primary" @click="searchDocuments">查询</el-button>
              <el-button size="small" @click="resetDocFilters">重置</el-button>
              <el-button v-if="canUpload" size="small" type="primary" plain @click="openUpload">上传文档</el-button>
              <el-button v-if="canUpload" size="small" @click="openUpload">批量导入</el-button>
              <el-button v-if="canRebuild" size="small" type="warning" plain @click="handleRebuild">重建向量</el-button>
              <el-button size="small" @click="loadDocuments">刷新</el-button>
            </div>

            <el-alert
              v-if="hasDocumentLocalFilters(docQuery)"
              class="admin-knowledge__alert"
              type="info"
              :closable="false"
              show-icon
              title="服务端文档列表只支持分页参数：关键词/处理状态/发布状态/知识点/文档类型只在当前页内筛选。"
            />

            <DocumentTable
              :documents="documents"
              :loading="docLoading"
              :error="docError"
              :total="docTotal"
              :page-num="docQuery.page_num"
              :page-size="docQuery.page_size"
              :active-kb-id="activeKbId"
              :can-delete="canDeleteDoc"
              :can-operate="canUpload"
              @detail="openDetail"
              @publish="handlePublish"
              @unpublish="handleUnpublish"
              @reparse="handleReparse"
              @remove="handleRemoveDocuments"
              @page-change="handleDocPage"
              @size-change="handleDocSize"
              @retry="loadDocuments"
            >
              <template #empty-action>
                <el-button v-if="canUpload" size="small" type="primary" @click="openUpload">
                  上传第一份资料
                </el-button>
              </template>
            </DocumentTable>
          </template>

          <template v-else-if="activeTab === 'points'">
            <el-alert
              v-if="pointError"
              class="admin-knowledge__alert"
              type="error"
              :closable="false"
              show-icon
              :title="pointError"
            >
              <el-button size="small" @click="loadPoints">重试</el-button>
            </el-alert>
            <KnowledgePointTree
              :subject="activeSubject"
              :can-create="canCreate"
              @updated="handlePointsUpdated"
            />
            <el-alert
              v-if="pointLoading"
              class="admin-knowledge__alert"
              type="info"
              :closable="false"
              title="知识点加载中…"
            />
          </template>

          <template v-else-if="activeTab === 'questions'">
            <QuestionTable
              :subject="activeSubject"
              :point-options="flatPoints"
              :can-operate="canUpload"
              :can-delete="canDeleteDoc"
            />
          </template>

          <template v-else-if="activeTab === 'tasks'">
            <ProcessingTaskPanel
              :tasks="tasks"
              :loading="taskLoading"
              :error="taskError"
              @refresh="loadDocuments"
              @retry="(documentId: number) => {
                const doc = documents.find((item) => item.id === documentId)
                if (doc) void handleReparse(doc)
              }"
            />
          </template>

          <template v-else>
            <RetrievalTestPanel
              :kb-id="activeKbId"
              :subject="activeSubject"
              :point-options="flatPoints"
            />
          </template>
        </div>
      </div>
    </div>

    <CreateKnowledgeBaseDialog
      v-model="createKbVisible"
      :knowledge-base="editingBase"
      @saved="handleBaseSaved"
    />

    <UploadKnowledgeDocumentDialog
      v-model="uploadVisible"
      :kb-id="activeKbId"
      :subject="activeSubject"
      @uploaded="handleUploaded"
    />

    <DocumentDetailDrawer
      v-model="detailVisible"
      :doc-id="detailDocId"
      :can-operate="canUpload"
      :can-delete="canDeleteDoc"
      @changed="handleUploaded"
      @remove="handleRemoveFromDrawer"
    />
  </div>
</template>

<style scoped>
.admin-knowledge__workspace {
  display: flex;
  align-items: stretch;
  background: var(--app-color-surface);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  overflow: hidden;
  min-height: 560px;
}

.admin-knowledge__main {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.admin-knowledge__content {
  flex: 1 1 auto;
  padding: var(--app-space-3) var(--app-space-4) var(--app-space-4);
  min-width: 0;
  overflow-x: hidden;
}

.admin-knowledge__toolbar {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  flex-wrap: wrap;
  margin-bottom: var(--app-space-3);
}

.admin-knowledge__keyword {
  width: 200px;
}

.admin-knowledge__select {
  width: 132px;
}

.admin-knowledge__alert {
  margin-bottom: var(--app-space-2);
}

/* 移动端：左侧列表收成顶部条，避免横向溢出 */
@media (max-width: 768px) {
  .admin-knowledge__workspace {
    flex-direction: column;
  }

  .admin-knowledge__workspace :deep(.kb-sidebar) {
    width: 100%;
    flex: 0 0 auto;
    max-height: 240px;
    border-right: none;
    border-bottom: var(--app-border-width) solid var(--app-color-border);
  }

  .admin-knowledge__keyword,
  .admin-knowledge__select {
    width: 100%;
  }
}
</style>
