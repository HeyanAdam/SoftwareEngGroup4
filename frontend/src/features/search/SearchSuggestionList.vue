<template>
  <div class="suggestion-list" role="listbox" aria-label="搜索联想">
    <p v-if="loading && !items.length" class="suggestion-list__loading" role="status">
      联想加载中…
    </p>

    <button
      v-for="(item, index) in items"
      :key="`${item.kind}-${item.text}`"
      type="button"
      role="option"
      class="suggestion-list__item"
      :class="{ 'suggestion-list__item--active': index === activeIndex }"
      :aria-selected="index === activeIndex"
      @click="emit('select', item)"
      @mousemove="emit('hover', index)"
    >
      <span class="suggestion-list__kind">{{ kindLabel(item.kind) }}</span>
      <HighlightText
        tag="span"
        class="suggestion-list__text"
        :html="item.highlight || item.text"
        :fallback="item.text"
      />
    </button>
  </div>
</template>

<script setup lang="ts">
import HighlightText from './components/HighlightText.vue'
import { SEARCH_SUGGESTION_KIND_LABELS, type SuggestionItem } from './search.types'

/**
 * 联想下拉：知识点、资料标题、最近/热门搜索与纠错建议（契约 §3.2）。
 * 用户输入的前缀由服务端标好 <em>，这里只做清洗渲染，前端不对文本再拼 HTML。
 */
withDefaults(
  defineProps<{
    items?: SuggestionItem[]
    activeIndex?: number
    loading?: boolean
  }>(),
  { items: () => [], activeIndex: -1, loading: false },
)

const emit = defineEmits<{
  select: [item: SuggestionItem]
  hover: [index: number]
  close: []
}>()

function kindLabel(kind: SuggestionItem['kind']): string {
  return SEARCH_SUGGESTION_KIND_LABELS[kind] ?? ''
}
</script>

<style scoped>
.suggestion-list {
  position: absolute;
  z-index: 20;
  top: calc(100% + var(--app-space-2));
  left: 0;
  right: 96px;
  max-height: 320px;
  overflow-y: auto;
  padding: var(--app-space-1);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: var(--app-color-surface);
  box-shadow: var(--app-shadow-popover);
}

.suggestion-list__loading {
  padding: var(--app-space-2) var(--app-space-3);
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-sm);
}

.suggestion-list__item {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  width: 100%;
  min-height: 44px;
  padding: var(--app-space-1) var(--app-space-3);
  border: none;
  border-radius: var(--app-radius-sm);
  background: transparent;
  color: var(--app-color-text);
  font-size: var(--app-font-size-sm);
  text-align: left;
  cursor: pointer;
}

.suggestion-list__item--active,
.suggestion-list__item:hover {
  background: var(--app-color-surface-soft);
}

.suggestion-list__kind {
  flex: none;
  padding: 0 var(--app-space-1);
  border-radius: var(--app-radius-sm);
  background: var(--app-color-bg);
  color: var(--app-color-text-secondary);
  font-size: var(--app-font-size-xs);
}

.suggestion-list__text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.suggestion-list__text :deep(em) {
  font-style: normal;
  font-weight: 600;
  color: var(--app-color-primary-strong);
}

@media (max-width: 640px) {
  .suggestion-list {
    right: 0;
  }
}
</style>
