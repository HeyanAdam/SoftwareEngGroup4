<template>
  <component :is="tag" class="highlight-text" v-html="safeHtml" />
</template>

<script setup lang="ts">
// [精读] 所属任务：全文检索（高亮文本安全渲染）。
// [精读] 定位：唯一允许 v-html 的地方；接收服务端 <em> 高亮片段，先经 sanitizeHighlight（DOMPurify 只放行 <em>、去属性）再渲染，用户输入永远不会直接拼进 HTML。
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
  padding: 0;
  border-radius: 0;
  background: transparent;
  color: var(--app-color-danger);
  font-style: normal;
  font-weight: 700;
}
</style>
