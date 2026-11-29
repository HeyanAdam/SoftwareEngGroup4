<script setup lang="ts">
/** 左侧知识库列表：搜索 + 选择 + 统计（成员 C 文档 §6） */
import { ref } from 'vue'
import { formatTime } from '../lib/status'
import type { KnowledgeBase } from '../types'

const props = defineProps<{
  bases: KnowledgeBase[]
  activeId: number | null
  loading: boolean
  error: string | null
  canCreate: boolean
}>()

const emit = defineEmits<{
  (event: 'select', id: number): void
  (event: 'search', keyword: string): void
  (event: 'create'): void
  (event: 'retry'): void
}>()

const keyword = ref('')

function handleSearch(): void {
  emit('search', keyword.value.trim())
}

function handleClear(): void {
  keyword.value = ''
  emit('search', '')
}

function failedHint(base: KnowledgeBase): string {
  const failed = base.failedCount ?? 0
  const published = base.publishedCount ?? 0
  return `已发布 ${published} · 失败 ${failed}`
}
</script>

<template>
  <aside class="kb-sidebar">
    <div class="kb-sidebar__head">
      <span class="kb-sidebar__title">知识库列表</span>
      <el-button v-if="canCreate" link type="primary" @click="emit('create')">新建</el-button>
    </div>

    <el-input
      v-model="keyword"
      class="kb-sidebar__search"
      placeholder="搜索名称 / 科目"
      clearable
      size="small"
      @keyup.enter="handleSearch"
      @clear="handleClear"
    />

    <div v-if="error" class="kb-sidebar__state">
      <p class="kb-sidebar__error">{{ error }}</p>
      <el-button size="small" @click="emit('retry')">重试</el-button>
    </div>

    <div v-else-if="loading" class="kb-sidebar__state">
      <el-skeleton :rows="4" animated />
    </div>

    <div v-else-if="!bases.length" class="kb-sidebar__state">
      <p class="kb-sidebar__empty">还没有知识库</p>
      <el-button v-if="canCreate" type="primary" size="small" @click="emit('create')">
        新建考研数学一知识库
      </el-button>
    </div>

    <ul v-else class="kb-sidebar__list">
      <li
        v-for="base in bases"
        :key="base.id"
        class="kb-sidebar__item"
        :class="{ 'is-active': base.id === props.activeId }"
        @click="emit('select', base.id)"
      >
        <div class="kb-sidebar__item-top">
          <span class="kb-sidebar__name" :title="base.name">{{ base.name }}</span>
          <el-tag size="small" :type="base.visibility === 1 ? 'success' : 'info'" disable-transitions>
            {{ base.visibility === 1 ? '公开' : '私有' }}
          </el-tag>
        </div>
        <div class="kb-sidebar__meta">
          <span>{{ base.subject }}</span>
          <span>文档 {{ base.docCount ?? '—' }}</span>
        </div>
        <div class="kb-sidebar__meta kb-sidebar__meta--sub">
          <span>{{ failedHint(base) }}</span>
          <span>{{ formatTime(base.updateTime) }}</span>
        </div>
      </li>
    </ul>
  </aside>
</template>

<style scoped>
.kb-sidebar {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 260px;
  flex: 0 0 260px;
  padding: 14px 12px;
  border-right: 1px solid var(--el-border-color-light);
  background: #fff;
  overflow: hidden;
}

.kb-sidebar__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.kb-sidebar__title {
  font-size: 14px;
  font-weight: 600;
  color: #1f2b26;
}

.kb-sidebar__search {
  width: 100%;
}

.kb-sidebar__state {
  padding: 8px 2px;
  font-size: 12px;
  color: #8a9a93;
}

.kb-sidebar__error {
  margin: 0 0 8px;
  color: #b07c72;
  line-height: 1.6;
  word-break: break-all;
}

.kb-sidebar__empty {
  margin: 0 0 8px;
}

.kb-sidebar__list {
  flex: 1 1 auto;
  margin: 0;
  padding: 0;
  list-style: none;
  overflow-y: auto;
}

.kb-sidebar__item {
  padding: 9px 10px;
  margin-bottom: 6px;
  border: 1px solid transparent;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s ease;
}

.kb-sidebar__item:hover {
  background: #f5f8f6;
}

.kb-sidebar__item.is-active {
  background: #eef4f1;
  border-color: #cfe0d7;
}

.kb-sidebar__item-top {
  display: flex;
  align-items: center;
  gap: 6px;
}

.kb-sidebar__name {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 13px;
  font-weight: 500;
  color: #1f2b26;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.kb-sidebar__meta {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-top: 4px;
  font-size: 11px;
  color: #8a9a93;
}

.kb-sidebar__meta--sub {
  color: #a5b1ab;
}
</style>
