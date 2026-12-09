<template>
  <div class="result-list">
    <SearchResultCard
      v-for="item in items"
      :key="item.id"
      :item="item"
      @open="emit('open', $event)"
      @ask-ai="emit('askAi', $event)"
      @select-knowledge-point="(id, name) => emit('selectKnowledgePoint', id, name)"
    />

    <footer class="result-list__pager">
      <el-button :disabled="page <= 1 || busy" @click="emit('prev')">上一页</el-button>
      <span class="result-list__page" aria-live="polite">第 {{ page }} 页</span>
      <el-button :disabled="!hasMore || busy" @click="emit('next')">下一页</el-button>
    </footer>
  </div>
</template>

<script setup lang="ts">
import SearchResultCard from './SearchResultCard.vue'
import type { SearchItem } from './search.types'

/**
 * 结果列表 + 游标翻页（契约 §3.6）
 * 翻页只回传游标意图，游标栈由页面维护；按钮禁用态同时用文案表达，不只靠颜色。
 */
withDefaults(
  defineProps<{
    items?: SearchItem[]
    /** 当前页码，从 1 开始；由 URL 恢复 */
    page?: number
    hasMore?: boolean
    busy?: boolean
  }>(),
  { items: () => [], page: 1, hasMore: false, busy: false },
)

const emit = defineEmits<{
  open: [item: SearchItem]
  askAi: [item: SearchItem]
  selectKnowledgePoint: [id: number | null, name: string]
  prev: []
  next: []
}>()
</script>

<style scoped>
.result-list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.result-list__pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--app-space-3);
  padding: var(--app-space-2) 0;
}

.result-list__page {
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.result-list__pager :deep(.el-button) {
  min-height: 44px;
}
</style>
