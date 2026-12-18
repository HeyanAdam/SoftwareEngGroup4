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
      <span class="suggestion-list__icon" aria-hidden="true">
        <svg viewBox="0 0 20 20" width="16" height="16" fill="none">
          <circle cx="8.5" cy="8.5" r="5.5" stroke="currentColor" stroke-width="1.8" />
          <path d="m12.7 12.7 4 4" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
        </svg>
      </span>
      <HighlightText
        tag="span"
        class="suggestion-list__text"
        :html="item.highlight || item.text"
        :fallback="item.text"
      />
      <span class="suggestion-list__kind">{{ kindLabel(item.kind) }}</span>
    </button>
  </div>
</template>

<script setup lang="ts">
import HighlightText from './components/HighlightText.vue'
import type { SuggestionItem } from './search.types'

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

function kindLabel(kind: SuggestionItem['kind']): string {
  return {
    KNOWLEDGE_POINT: '知识点',
    DOCUMENT: '资料',
    CORRECTION: '纠错',
    RECENT_SEARCH: '最近',
    HOT_SEARCH: '热门',
  }[kind]
}

const emit = defineEmits<{
  select: [item: SuggestionItem]
  hover: [index: number]
  close: []
}>()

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

.suggestion-list__icon {
  flex: none;
  display: inline-flex;
  color: var(--app-color-text-muted);
}

.suggestion-list__text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.suggestion-list__text :deep(em) {
  font-style: normal;
  font-weight: 600;
  color: var(--app-color-danger);
}

.suggestion-list__kind {
  flex: none;
  padding: 1px 6px;
  border-radius: 999px;
  color: var(--app-color-text-muted);
  font-size: 11px;
  background: #f2f4f3;
}

@media (max-width: 640px) {
  .suggestion-list {
    right: 0;
  }
}
</style>
