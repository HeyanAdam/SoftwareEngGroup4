<script setup lang="ts">
/**
 * 处理任务标签页（成员 C 文档 §13）
 * 契约没有任务列表接口，这里由文档派生：只显示处理中/失败文档，进度拿不到就显示「—」，不伪造。
 */
import DocumentStatusTag from './DocumentStatusTag.vue'
import { formatTime } from '../lib/status'
import type { ProcessingTask } from '../types'

defineProps<{
  tasks: ProcessingTask[]
  loading: boolean
  error: string | null
}>()

const emit = defineEmits<{
  (event: 'retry', documentId: number): void
  (event: 'refresh'): void
}>()
</script>

<template>
  <div class="task-panel">
    <div class="task-panel__toolbar">
      <el-button size="small" :loading="loading" @click="emit('refresh')">刷新</el-button>
      <span class="task-panel__tip">
        任务由文档处理状态派生（契约未提供独立任务接口），失败任务可直接重试文档。
      </span>
    </div>

    <el-alert v-if="error" class="task-panel__alert" type="error" :closable="false" show-icon :title="error">
      <el-button size="small" @click="emit('refresh')">重试</el-button>
    </el-alert>

    <el-table v-loading="loading" :data="tasks" border stripe class="task-panel__table">
      <el-table-column prop="documentName" label="文档名称" min-width="200">
        <template #default="{ row }">
          <span class="task-panel__name" :title="row.documentName">{{ row.documentName }}</span>
        </template>
      </el-table-column>
      <el-table-column label="当前阶段" width="106">
        <template #default="{ row }">
          <DocumentStatusTag :status="row.stage" />
        </template>
      </el-table-column>
      <el-table-column label="进度" width="92">
        <template #default="{ row }">
          <span v-if="row.progress === null" class="task-panel__muted">—（服务端未提供）</span>
          <el-progress v-else :percentage="row.progress" :stroke-width="8" />
        </template>
      </el-table-column>
      <el-table-column prop="retryCount" label="重试次数" width="88" align="right" />
      <el-table-column label="错误原因" min-width="200">
        <template #default="{ row }">
          <span v-if="row.errorMsg" class="task-panel__error">{{ row.errorMsg }}</span>
          <span v-else class="task-panel__muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="开始时间" width="126">
        <template #default="{ row }">{{ formatTime(row.startTime) }}</template>
      </el-table-column>
      <el-table-column label="更新时间" width="126">
        <template #default="{ row }">{{ formatTime(row.updateTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <div class="task-panel__actions">
            <el-button
              v-if="row.stage === 'FAILED'"
              link
              type="primary"
              @click="emit('retry', row.documentId)"
            >
              重试文档
            </el-button>
            <span class="task-panel__disabled" title="契约未提供取消异步任务接口">取消</span>
          </div>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="当前没有处理中的任务" :image-size="70" />
      </template>
    </el-table>
  </div>
</template>

<style scoped>
.task-panel__toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.task-panel__tip {
  font-size: 12px;
  color: var(--app-color-text-muted);
}

.task-panel__alert {
  margin-bottom: 10px;
}

.task-panel__table {
  width: 100%;
}

.task-panel__name {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.task-panel__muted {
  font-size: 12px;
  color: var(--app-color-text-muted);
}

.task-panel__error {
  display: block;
  font-size: 12px;
  line-height: 1.6;
  color: var(--app-color-danger);
  white-space: pre-wrap;
  word-break: break-word;
}

.task-panel__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.task-panel__disabled {
  font-size: 12px;
  color: #c0c4cc;
  cursor: not-allowed;
}
</style>
