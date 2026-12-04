<template>
  <component :is="tag" class="highlight-text" v-html="safeHtml" />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { sanitizeHighlight } from '../search.highlight'

const props = withDefaults(
  defineProps<{
    html?: string | null
    /** 语义标签：标题用 h2/h3，摘要用 p */
    tag?: string
    /** 空内容时的兜底文案（纯文本） */
    fallback?: string
  }>(),
  { html: '', tag: 'p', fallback: '' },
)

const safeHtml = computed(() => sanitizeHighlight(props.html) || props.fallback)
</script>

<style scoped>
.highlight-text {
  margin: 0;
}

.highlight-text :deep(em) {
  padding: 0 2px;
  border-radius: var(--app-radius-sm);
  background: var(--app-color-accent);
  color: inherit;
  font-style: normal;
  font-weight: 600;
}
</style>
