<script setup lang="ts">
/** 文档表格（成员 C 文档 §8.3 ~ §8.5）：长文件名不撑破、知识点标签可换行、批量选择需权限 */
import { ref } from 'vue'
import AppEmptyState from '../../../../shared/components/AppEmptyState.vue'
import AppStatusTag from '../../../../shared/components/AppStatusTag.vue'
import DocumentStatusTag from './DocumentStatusTag.vue'
import { DOC_TYPE_LABEL, formatFileSize, formatTime } from '../lib/status'
import type { KnowledgeDocument } from '../types'

const props = defineProps<{
  documents: KnowledgeDocument[]
  loading: boolean
  error: string | null
  total: number
  pageNum: number
  pageSize: number
  activeKbId: number | null
  canDelete: boolean
  canOperate: boolean
}>()
void props

const emit = defineEmits<{
  (event: 'detail', doc: KnowledgeDocument): void
  (event: 'publish', doc: KnowledgeDocument): void
  (event: 'unpublish', doc: KnowledgeDocument): void
  (event: 'reparse', doc: KnowledgeDocument): void
  (event: 'remove', docs: KnowledgeDocument[]): void
  (event: 'page-change', page: number): void
  (event: 'size-change', size: number): void
  (event: 'retry'): void
}>()

const selected = ref<KnowledgeDocument[]>([])

function handleSelectionChange(rows: KnowledgeDocument[]): void {
  selected.value = rows
}

function handleBatchRemove(): void {
  if (!selected.value.length) return
  emit('remove', [...selected.value])
}

function handleSingleRemove(doc: KnowledgeDocument): void {
  emit('remove', [doc])
}
</script>

<template>
  <div class="doc-table">
    <div v-if="canDelete && documents.length" class="doc-table__batch">
      <span class="doc-table__batch-tip">已选 {{ selected.length }} 份文档</span>
      <el-button size="small" type="danger" plain :disabled="!selected.length" @click="handleBatchRemove">
        删除所选
      </el-button>
    </div>

    <el-alert
      v-if="error"
      class="doc-table__alert"
      type="error"
      :closable="false"
      show-icon
      :title="error"
    >
      <el-button size="small" @click="emit('retry')">重试</el-button>
    </el-alert>

    <el-table
      v-loading="loading"
      :data="documents"
      border
      stripe
      class="doc-table__table"
      row-key="id"
      @selection-change="handleSelectionChange"
    >
      <el-table-column v-if="canDelete" type="selection" width="42" reserve-selection />
      <el-table-column label="文件名" min-width="220">
        <template #default="{ row }">
          <span class="doc-table__filename" :title="row.originalFilename">{{ row.originalFilename }}</span>
        </template>
      </el-table-column>
      <el-table-column label="文档类型" width="96">
        <template #default="{ row }">{{ DOC_TYPE_LABEL[row.docType as keyof typeof DOC_TYPE_LABEL] ?? row.docType }}</template>
      </el-table-column>
      <el-table-column label="知识点" min-width="150">
        <template #default="{ row }">
          <div v-if="row.knowledgePoints.length" class="doc-table__points">
            <AppStatusTag v-for="point in row.knowledgePoints" :key="point.id" type="info">
              {{ point.name }}
            </AppStatusTag>
          </div>
          <span v-else class="doc-table__muted">未绑定</span>
        </template>
      </el-table-column>
      <el-table-column prop="chunkCount" label="切片数" width="76" align="right" />
      <el-table-column label="处理状态" width="94">
        <template #default="{ row }">
          <DocumentStatusTag :status="row.status" />
        </template>
      </el-table-column>
      <el-table-column label="发布状态" width="94">
        <template #default="{ row }">
          <DocumentStatusTag :status="row.publishStatus" mode="publish" />
        </template>
      </el-table-column>
      <el-table-column label="文件大小" width="92" align="right">
        <template #default="{ row }">{{ formatFileSize(row.fileSize) }}</template>
      </el-table-column>
      <el-table-column label="更新时间" width="126">
        <template #default="{ row }">{{ formatTime(row.updateTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <div class="doc-table__actions">
            <el-button link type="primary" @click="emit('detail', row)">详情</el-button>
            <el-button
              v-if="canOperate && row.status === 'READY' && row.publishStatus !== 'PUBLISHED'"
              link
              type="primary"
              @click="emit('publish', row)"
            >
              发布
            </el-button>
            <el-button
              v-if="canOperate && row.publishStatus === 'PUBLISHED'"
              link
              type="warning"
              @click="emit('unpublish', row)"
            >
              撤回
            </el-button>
            <el-button v-if="canOperate" link type="primary" @click="emit('reparse', row)">重解析</el-button>
            <el-button v-if="canDelete" link type="danger" @click="handleSingleRemove(row)">删除</el-button>
          </div>
        </template>
      </el-table-column>
      <template #empty>
        <AppEmptyState
          compact
          title="当前知识库还没有文档"
          description="上传资料后，这里会显示解析与发布进度"
        >
          <template v-if="$slots['empty-action']" #actions>
            <slot name="empty-action" />
          </template>
        </AppEmptyState>
      </template>
    </el-table>

    <div class="doc-table__pager">
      <el-pagination
        :current-page="pageNum"
        :page-size="pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        @current-change="(page: number) => emit('page-change', page)"
        @size-change="(size: number) => emit('size-change', size)"
      />
    </div>

    <p v-if="!activeKbId" class="doc-table__hint">请先在左侧选择知识库</p>
  </div>
</template>

<style scoped>
.doc-table__batch {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  margin-bottom: var(--app-space-2);
}

.doc-table__batch-tip {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-secondary);
}

.doc-table__alert {
  margin-bottom: var(--app-space-2);
}

.doc-table__table {
  width: 100%;
}

.doc-table__filename {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  word-break: break-all;
}

.doc-table__points {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1);
  width: 100%;
}

.doc-table__points :deep(.el-tag) {
  max-width: 100%;
}

.doc-table__muted {
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-xs);
}

.doc-table__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1);
}

.doc-table__pager {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--app-space-3);
  overflow-x: auto;
}

.doc-table__hint {
  margin: var(--app-space-2) 0 0;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}
</style>
