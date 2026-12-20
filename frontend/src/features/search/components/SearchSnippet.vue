<template>
  <div class="search-snippet" v-html="renderedHtml" />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import 'katex/dist/katex.min.css'
import { renderSearchSnippet } from '../search.markdown'

const props = defineProps<{ source?: string | null }>()
const renderedHtml = computed(() => renderSearchSnippet(props.source))
</script>

<style scoped>
.search-snippet {
  min-width: 0;
  max-width: 100%;
  margin: 0;
  overflow-wrap: anywhere;
}

.search-snippet :deep(:first-child) {
  margin-top: 0;
}

.search-snippet :deep(:last-child) {
  margin-bottom: 0;
}

.search-snippet :deep(p) {
  margin: 0 0 0.55em;
}

.search-snippet :deep(h1),
.search-snippet :deep(h2),
.search-snippet :deep(h3),
.search-snippet :deep(h4),
.search-snippet :deep(h5),
.search-snippet :deep(h6) {
  margin: 0.55em 0 0.35em;
  color: inherit;
  font-size: 1em;
  font-weight: 600;
  line-height: inherit;
}

.search-snippet :deep(ul),
.search-snippet :deep(ol) {
  margin: 0.4em 0 0.55em;
  padding-left: 1.5em;
}

.search-snippet :deep(li + li) {
  margin-top: 0.2em;
}

.search-snippet :deep(blockquote) {
  margin: 0.55em 0;
  padding: 0.25em 0 0.25em 0.75em;
  border-left: 3px solid var(--app-color-border);
  color: var(--app-color-text-muted);
}

.search-snippet :deep(code) {
  padding: 0.1em 0.35em;
  border-radius: var(--app-radius-sm);
  background: var(--app-color-bg);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.92em;
}

.search-snippet :deep(pre) {
  max-width: 100%;
  margin: 0.55em 0;
  padding: var(--app-space-2) var(--app-space-3);
  overflow-x: auto;
  border-radius: var(--app-radius-sm);
  background: var(--app-color-bg);
}

.search-snippet :deep(pre code) {
  padding: 0;
  background: transparent;
}

.search-snippet :deep(a) {
  color: var(--app-color-primary);
  text-decoration: underline;
  text-underline-offset: 2px;
}

.search-snippet :deep(table) {
  display: block;
  max-width: 100%;
  margin: 0.55em 0;
  overflow-x: auto;
  border-collapse: collapse;
}

.search-snippet :deep(th),
.search-snippet :deep(td) {
  padding: 0.25em 0.5em;
  border: 1px solid var(--app-color-border);
  text-align: left;
}

.search-snippet :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: var(--app-radius-sm);
}

.search-snippet :deep(.search-hit) {
  padding: 0;
  border-radius: 0;
  background: transparent;
  color: var(--app-color-danger);
  font-style: normal;
  font-weight: 700;
}

.search-snippet :deep(.katex) {
  font-size: 1.05em;
}

.search-snippet :deep(.katex-display) {
  max-width: 100%;
  margin: 0.65em 0;
  padding: 0.15em 0;
  overflow-x: auto;
  overflow-y: hidden;
}
</style>
