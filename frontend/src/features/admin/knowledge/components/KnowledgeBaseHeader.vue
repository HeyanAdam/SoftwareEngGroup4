<script setup lang="ts">
/** 当前知识库头部：基础信息 + 五个标签页 + 刷新/新建（成员 C 文档 §5、§6） */
import { formatTime } from '../lib/status'
import type { KnowledgeBase, KnowledgeTab } from '../types'

defineProps<{
  knowledgeBase: KnowledgeBase | null
  activeTab: KnowledgeTab
  canCreate: boolean
  canDelete: boolean
  loading: boolean
}>()

const emit = defineEmits<{
  (event: 'change-tab', tab: KnowledgeTab): void
  (event: 'refresh'): void
  (event: 'create'): void
  (event: 'edit'): void
  (event: 'remove'): void
}>()

const TABS: Array<{ value: KnowledgeTab; label: string }> = [
  { value: 'documents', label: '文档管理' },
  { value: 'points', label: '知识点' },
  { value: 'questions', label: '题库' },
  { value: 'tasks', label: '处理任务' },
  { value: 'retrieval', label: '检索测试' },
]
</script>

<template>
  <section class="kb-header">
    <div class="kb-header__row">
      <div class="kb-header__info">
        <template v-if="knowledgeBase">
          <div class="kb-header__title-line">
            <h3 class="kb-header__name" :title="knowledgeBase.name">{{ knowledgeBase.name }}</h3>
            <el-tag size="small" :type="knowledgeBase.visibility === 1 ? 'success' : 'info'" disable-transitions>
              {{ knowledgeBase.visibility === 1 ? '公开' : '私有' }}
            </el-tag>
            <el-tag size="small" type="info" disable-transitions>{{ knowledgeBase.subject }}</el-tag>
          </div>
          <p class="kb-header__desc">{{ knowledgeBase.description || '暂无描述' }}</p>
          <div class="kb-header__stats">
            <span>文档 {{ knowledgeBase.docCount ?? '—' }}</span>
            <span>已发布 {{ knowledgeBase.publishedCount ?? '—' }}</span>
            <span>失败 {{ knowledgeBase.failedCount ?? '—' }}</span>
            <span>更新于 {{ formatTime(knowledgeBase.updateTime) }}</span>
          </div>
        </template>
        <template v-else>
          <h3 class="kb-header__name">知识库管理</h3>
          <p class="kb-header__desc">
            题库和知识点是全局内容，可直接管理；上传文档与检索测试需先新建或选择一个知识库。
          </p>
        </template>
      </div>

      <div class="kb-header__actions">
        <el-button size="small" :loading="loading" @click="emit('refresh')">刷新</el-button>
        <el-button v-if="canCreate" type="primary" size="small" @click="emit('create')">
          新建知识库
        </el-button>
        <el-button v-if="knowledgeBase && canCreate" size="small" @click="emit('edit')">
          编辑
        </el-button>
        <el-button
          v-if="knowledgeBase && canDelete"
          size="small"
          type="danger"
          plain
          @click="emit('remove')"
        >
          删除
        </el-button>
      </div>
    </div>

    <el-tabs
      :model-value="activeTab"
      class="kb-header__tabs"
      @update:model-value="(value: string | number) => emit('change-tab', value as KnowledgeTab)"
    >
      <el-tab-pane
        v-for="tab in TABS"
        :key="tab.value"
        :label="tab.label"
        :name="tab.value"
        :disabled="!knowledgeBase && ['documents', 'tasks', 'retrieval'].includes(tab.value)"
      />
    </el-tabs>
  </section>
</template>

<style scoped>
.kb-header {
  background: var(--app-gradient-surface);
  border-bottom: 1px solid var(--el-border-color-light);
  padding: 14px 16px 0;
}

.kb-header__row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.kb-header__info {
  min-width: 0;
  flex: 1 1 260px;
}

.kb-header__title-line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.kb-header__name {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: #1f2b26;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}

.kb-header__desc {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--app-color-text-muted);
  word-break: break-word;
}

.kb-header__stats {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--app-color-text-secondary);
}

.kb-header__actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.kb-header__tabs {
  margin-top: 12px;
}

.kb-header__tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}
</style>
