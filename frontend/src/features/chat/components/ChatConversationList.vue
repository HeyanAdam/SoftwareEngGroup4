<template>
  <el-card class="conv-list" shadow="never">
    <template #header>
      <div class="conv-list__header">
        <span class="conv-list__title">会话（{{ conversations.length }}）</span>
        <el-button link type="primary" size="small" :disabled="creatingDisabled" @click="emit('create')">
          新建会话
        </el-button>
      </div>
    </template>

    <el-skeleton v-if="loading" :rows="4" animated />

    <el-empty v-else-if="!conversations.length" description="暂无会话" :image-size="60" />

    <ul v-else class="conv-list__items">
      <li
        v-for="item in conversations"
        :key="item.id"
        class="conv-list__item"
        :class="{ 'is-active': item.id === activeId }"
        @click="emit('select', item.id)"
      >
        <input
          v-if="editingId === item.id"
          ref="editInputRef"
          v-model="editText"
          class="conv-list__edit-input"
          maxlength="50"
          placeholder="会话标题"
          @click.stop
          @keyup.enter="saveRename(item.id)"
          @keyup.esc="cancelRename"
          @blur="saveRename(item.id)"
        />
        <template v-else>
          <div class="conv-list__item-title" :title="item.title" @dblclick="startRename(item)">
            {{ item.title || '未命名会话' }}
          </div>
          <div class="conv-list__item-meta">
            <span>{{ formatTime(item.updateTime) }}</span>
            <span class="conv-list__actions">
              <button type="button" class="conv-list__action" @click.stop="startRename(item)">
                重命名
              </button>
              <el-button link type="danger" size="small" @click.stop="emit('remove', item.id)">
                删除
              </el-button>
            </span>
          </div>
        </template>
      </li>
    </ul>
  </el-card>
</template>

<script setup lang="ts">
import { nextTick, ref } from 'vue'
import type { ChatConversationRecord } from '../types'

interface Props {
  /** 后端会话记录（ChatController 返回的字段） */
  conversations: ChatConversationRecord[]
  activeId: number | null
  loading: boolean
  /** 正在生成时禁止新建会话，避免并发 */
  creatingDisabled?: boolean
}

withDefaults(defineProps<Props>(), {
  creatingDisabled: false,
})

const emit = defineEmits<{
  select: [conversationId: number]
  remove: [conversationId: number]
  rename: [conversationId: number, title: string]
  create: []
}>()

/** 正在编辑的会话 ID；null 表示非编辑态 */
const editingId = ref<number | null>(null)
const editText = ref('')
const editInputRef = ref<HTMLInputElement | null>(null)

/** 进入重命名：预填当前标题并聚焦输入框 */
function startRename(item: ChatConversationRecord): void {
  editingId.value = item.id
  editText.value = item.title || ''
  void nextTick(() => editInputRef.value?.focus())
}

/** 取消编辑，不保存 */
function cancelRename(): void {
  editingId.value = null
  editText.value = ''
}

/** 保存重命名：标题去空白后非空才提交；空则取消 */
function saveRename(id: number): void {
  if (editingId.value !== id) return
  const trimmed = editText.value.trim()
  if (trimmed) emit('rename', id, trimmed)
  cancelRename()
}

/** 今天显示 HH:mm，其余显示 MM-DD（字段为后端 updateTime） */
function formatTime(iso: string): string {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return iso
  const pad = (value: number): string => String(value).padStart(2, '0')
  const now = new Date()
  const sameDay =
    date.getFullYear() === now.getFullYear() &&
    date.getMonth() === now.getMonth() &&
    date.getDate() === now.getDate()
  if (sameDay) return `${pad(date.getHours())}:${pad(date.getMinutes())}`
  return `${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}
</script>

<style scoped>
.conv-list {
  height: 100%;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
}

.conv-list :deep(.el-card__body) {
  flex: 1;
  overflow-y: auto;
  padding: 8px;
}

.conv-list :deep(.el-empty) {
  padding: 12px 0;
}

.conv-list__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.conv-list__title {
  font-size: 14px;
  font-weight: 600;
}

.conv-list__items {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.conv-list__item {
  padding: 8px 10px;
  border-radius: 14px;
  cursor: pointer;
  border: 1px solid transparent;
  transition:
    background-color 0.15s ease,
    border-color 0.15s ease,
    box-shadow 0.15s ease;
}

.conv-list__item:hover {
  background: #f6f9f7;
}

.conv-list__item.is-active {
  background: linear-gradient(90deg, #e1f1d3, #f7fcef);
  border-color: #c9dfbb;
  box-shadow: inset 3px 0 0 var(--app-color-primary);
}

.conv-list__item-title {
  font-size: 13px;
  line-height: 1.4;
  color: var(--el-text-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.conv-list__item-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.conv-list__actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  opacity: 0;
  transition: opacity 0.15s ease;
}

.conv-list__item:hover .conv-list__actions,
.conv-list__item:focus-within .conv-list__actions {
  opacity: 1;
}

.conv-list__action {
  border: none;
  background: none;
  padding: 0 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  cursor: pointer;
}

.conv-list__action:hover {
  color: var(--el-color-primary);
}

.conv-list__edit-input {
  width: 100%;
  padding: 4px 6px;
  font-size: 13px;
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 7px;
  outline: none;
  box-sizing: border-box;
}
</style>
