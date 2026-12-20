<template>
  <article class="result-card">
    <div class="result-card__head">
      <AppStatusTag :type="tagType">{{ label }}</AppStatusTag>
      <HighlightText
        tag="h2"
        class="result-card__title"
        :html="item.titleHighlight || item.title"
        :fallback="item.title"
      />
    </div>

    <SearchSnippet class="result-card__snippet" :source="item.snippet" />

    <div class="result-card__meta">
      <span class="result-card__meta-item">{{ item.subjectName }}</span>
      <button
        v-for="(point, index) in item.knowledgePointNames"
        :key="point"
        type="button"
        class="result-card__meta-item result-card__point"
        :title="`按知识点「${point}」筛选`"
        @click="selectPoint(index, point)"
      >
        <HighlightText tag="span" :html="item.knowledgePointHighlights?.[index] || point" />
      </button>
      <span v-if="item.pageNo" class="result-card__meta-item">第 {{ item.pageNo }} 页</span>
      <span v-if="isQuestion && item.difficulty" class="result-card__meta-item">
        难度：{{ difficultyLabel }}
      </span>
    </div>

    <div class="result-card__actions">
      <template v-if="isQuestion">
        <el-button type="primary" @click="emit('open', item)">开始练习</el-button>
      </template>
      <template v-else>
        <el-button @click="emit('open', item)">查看摘要</el-button>
        <el-button link type="primary" @click="emit('askAi', item)">问 AI</el-button>
      </template>
    </div>
  </article>
</template>

<script setup lang="ts">
// [精读] 所属任务：全文检索（单条结果卡片）。
// [精读] 展示：类型标签（讲义/知识卡/题目）、标题或 titleHighlight、snippet 摘要、知识点标签、题目难度；emit open（打开抽屉）、askAi（问 AI）、selectKnowledgePoint（点击知识点）。
// [精读] 易混：卡片上的“开始练习”（题目）和“查看摘要”（资料）最终都调用 openDetail 打开同一个抽屉，并没有直接跳转到做题页；题目结果不包含答案/解析。
import { computed } from 'vue'
import AppStatusTag from '../../shared/components/AppStatusTag.vue'
import HighlightText from './components/HighlightText.vue'
import SearchSnippet from './components/SearchSnippet.vue'
import {
  SEARCH_DIFFICULTY_LABELS,
  SEARCH_TYPE_LABELS,
  type SearchItem,
} from './search.types'

/**
 * 结果卡（契约 §5.6）
 * - 资料：类型、高亮标题、高亮摘要、科目、知识点、页码、查看资料、问 AI；
 * - 题目：类型、题干预览、难度、知识点、开始练习，绝不展示答案与解析。
 */
const props = defineProps<{ item: SearchItem }>()

const emit = defineEmits<{
  open: [item: SearchItem]
  askAi: [item: SearchItem]
  selectKnowledgePoint: [id: number | null, name: string]
}>()

/** 知识点可点：有 id 就按 id 筛选，没有 id 时按名称提示，不伪造参数 */
function selectPoint(index: number, name: string): void {
  emit('selectKnowledgePoint', props.item.knowledgePointIds?.[index] ?? null, name)
}

const isQuestion = computed(() => props.item.resultType === 'QUESTION')
const label = computed(() => SEARCH_TYPE_LABELS[props.item.resultType])
const tagType = computed(() => {
  if (props.item.resultType === 'QUESTION') return 'warning'
  if (props.item.resultType === 'KNOWLEDGE_CARD') return 'success'
  return 'info'
})
const difficultyLabel = computed(() => {
  const difficulty = props.item.difficulty
  return difficulty ? SEARCH_DIFFICULTY_LABELS[difficulty] ?? difficulty : ''
})
</script>

<style scoped>
.result-card {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  padding: var(--app-space-4);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: var(--app-color-surface);
}

.result-card__head {
  display: flex;
  align-items: flex-start;
  gap: var(--app-space-2);
}

.result-card__title {
  font-size: var(--app-font-size-md);
  font-weight: 600;
  line-height: var(--app-line-height-tight);
  color: var(--app-color-text);
}

.result-card__snippet {
  font-size: var(--app-font-size-sm);
  line-height: var(--app-line-height-base);
  color: var(--app-color-text-secondary);
}

.result-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.result-card__meta-item {
  padding: 2px var(--app-space-2);
  border-radius: var(--app-radius-sm);
  background: var(--app-color-bg);
}

.result-card__point {
  border: none;
  color: var(--app-color-primary);
  font: inherit;
  font-size: var(--app-font-size-xs);
  cursor: pointer;
}

.result-card__point:hover {
  background: var(--app-color-surface-soft);
}

.result-card__point :deep(em) {
  font-style: normal;
  font-weight: 600;
  color: var(--app-color-accent-strong, var(--app-color-primary-strong));
}

.result-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
  margin-top: var(--app-space-1);
}

.result-card__actions :deep(.el-button) {
  min-height: 44px;
}
</style>
