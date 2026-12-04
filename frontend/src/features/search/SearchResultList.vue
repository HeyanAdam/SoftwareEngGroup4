<template>
  <div class="result-list">
    <SearchResultCard
      v-for="item in items"
      :key="item.id"
      :item="item"
      @open="emit('open', $event)"
      @ask-ai="emit('askAi', $event)"
    />

    <footer class="result-list__pager">
      <el-button :disabled="pageIndex <= 0 || busy" @click="emit('prev')">上一页</el-button>
      <span class="result-list__page" aria-live="polite">第 {{ pageIndex + 1 }} 页</span>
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
    pageIndex?: number
    hasMore?: boolean
    busy?: boolean
  }>(),
  { items: () => [], pageIndex: 0, hasMore: false, busy: false },
)

const emit = defineEmits<{
  open: [item: SearchItem]
  askAi: [item: SearchItem]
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
