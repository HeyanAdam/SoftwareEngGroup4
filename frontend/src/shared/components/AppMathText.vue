<template>
  <div class="app-math-text" v-html="renderedHtml" />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import 'katex/dist/katex.min.css'
import { renderMathText } from '../utils/mathText'

const props = defineProps<{ source?: string | null }>()
const renderedHtml = computed(() => renderMathText(props.source))
</script>

<style scoped>
.app-math-text {
  min-width: 0;
  max-width: 100%;
  overflow-wrap: anywhere;
}

.app-math-text :deep(:first-child) {
  margin-top: 0;
}

.app-math-text :deep(:last-child) {
  margin-bottom: 0;
}

.app-math-text :deep(p) {
  margin: 0 0 0.5em;
}

.app-math-text :deep(h1),
.app-math-text :deep(h2),
.app-math-text :deep(h3),
.app-math-text :deep(h4),
.app-math-text :deep(h5),
.app-math-text :deep(h6) {
  margin: 0.5em 0 0.3em;
  color: inherit;
  font-size: 1em;
  line-height: inherit;
}

.app-math-text :deep(ul),
.app-math-text :deep(ol) {
  margin: 0.4em 0 0.5em;
  padding-left: 1.5em;
}

.app-math-text :deep(code) {
  padding: 0.1em 0.35em;
  border-radius: var(--app-radius-sm);
  background: var(--app-color-bg);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}

.app-math-text :deep(pre) {
  max-width: 100%;
  margin: 0.5em 0;
  padding: var(--app-space-2) var(--app-space-3);
  overflow-x: auto;
  border-radius: var(--app-radius-sm);
  background: var(--app-color-bg);
}

.app-math-text :deep(.katex) {
  font-size: 1.06em;
}

.app-math-text :deep(.katex-display) {
  max-width: 100%;
  margin: 0.6em 0;
  padding: 0.1em 0;
  overflow-x: auto;
  overflow-y: hidden;
}
</style>
