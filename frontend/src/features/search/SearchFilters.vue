<template>
  <section class="filters" aria-label="搜索筛选">
    <button
      class="filters__toggle"
      type="button"
      :aria-expanded="open ? 'true' : 'false'"
      @click="open = !open"
    >
      筛选<span v-if="activeCount">（{{ activeCount }}）</span>
    </button>

    <div class="filters__panel" :class="{ 'filters__panel--open': open }">
      <div class="filters__group">
        <h3 class="filters__title">资料类型</h3>
        <div class="filters__chips">
          <button
            v-for="option in TYPE_OPTIONS"
            :key="option"
            type="button"
            class="filters__chip"
            :class="{ 'filters__chip--active': option === modelValue.type }"
            :aria-pressed="option === modelValue.type"
            @click="patch({ type: option })"
          >
            {{ SEARCH_TYPE_LABELS[option] }}
          </button>
        </div>
      </div>

      <div class="filters__group">
        <h3 class="filters__title">科目</h3>
        <div class="filters__chips">
          <button
            v-for="option in subjectOptions"
            :key="option"
            type="button"
            class="filters__chip"
            :class="{ 'filters__chip--active': option === modelValue.subjectCode }"
            :aria-pressed="option === modelValue.subjectCode"
            @click="patch({ subjectCode: option })"
          >
            {{ SEARCH_SUBJECT_LABELS[option] }}
          </button>
        </div>
        <p class="filters__hint">{{ subjectHint }}</p>
      </div>

      <div class="filters__group">
        <h3 class="filters__title">知识点</h3>
        <div v-if="modelValue.knowledgePointId" class="filters__active-point">
          <span>{{ knowledgePointName || `知识点 #${modelValue.knowledgePointId}` }}</span>
          <button type="button" class="filters__clear-point" @click="patch({ knowledgePointId: null })">
            移除
          </button>
        </div>
        <p v-else class="filters__hint">在联想或结果中点选知识点即可收窄范围。</p>
      </div>

      <div class="filters__group">
        <h3 class="filters__title">排序</h3>
        <div class="filters__chips">
          <button
            v-for="option in SORT_OPTIONS"
            :key="option"
            type="button"
            class="filters__chip"
            :class="{ 'filters__chip--active': option === modelValue.sort }"
            :aria-pressed="option === modelValue.sort"
            @click="patch({ sort: option })"
          >
            {{ SEARCH_SORT_LABELS[option] }}
          </button>
        </div>
      </div>

      <button v-if="activeCount" type="button" class="filters__reset" @click="reset">
        清除筛选
      </button>
    </div>
  </section>
</template>

<script setup lang="ts">
// [精读] 所属任务：全文检索（筛选栏组件）。
// [精读] 定位：展示并修改 type（全部/讲义/知识卡/题目）、subjectCode、knowledgePointId、sort 四个筛选条件；变化时 emit update:modelValue 给 SearchPage 写入 URL，组件自己不请求数据。
// [精读] 易混：筛选值受控于 props.modelValue；组件内只有 open 这个窄屏折叠状态。科目列表来自后端 /search/subjects，未收录资料的科目不展示（URL 显式指定的例外，为了能显示空态）。
import { computed, ref } from 'vue'
import {
  SEARCH_SORT_LABELS,
  SEARCH_SUBJECT_LABELS,
  SEARCH_TYPE_LABELS,
  type SearchFilterValue,
  type SearchSort,
  type SearchSubjectCode,
  type SearchSubjectOption,
  type SearchTypeFilter,
} from './search.types'

/**
 * 筛选栏（契约 §5.5 + §8.2）
 * - 只改参数，不在本地重新过滤结果；
 * - 科目列表来自后端 /search/subjects，只有真正收录了资料的科目才出现；
 * - 窄屏折叠为可展开面板，宽屏常驻。
 */
const props = withDefaults(
  defineProps<{
    modelValue: SearchFilterValue
    knowledgePointName?: string
    /** 后端返回的已收录科目；未收录的科目不展示，避免点了没结果 */
    subjects?: SearchSubjectOption[]
  }>(),
  { knowledgePointName: '', subjects: () => [] },
)

const emit = defineEmits<{ 'update:modelValue': [value: SearchFilterValue] }>()

const TYPE_OPTIONS: SearchTypeFilter[] = ['ALL', 'LECTURE', 'KNOWLEDGE_CARD', 'QUESTION']
const SORT_OPTIONS: SearchSort[] = ['relevance', 'updatedAt', 'difficulty']

const open = ref(false)

const subjectOptions = computed<SearchSubjectCode[]>(() => {
  const available = props.subjects
    .filter((subject) => subject.documentCount > 0)
    .map((subject) => subject.code)
  // URL 里显式指定的科目即使暂时没有资料也要保留，便于看到「该科目暂无资料」的空态
  if (props.modelValue.subjectCode !== 'ALL' && !available.includes(props.modelValue.subjectCode)) {
    available.push(props.modelValue.subjectCode)
  }
  return ['ALL', ...available]
})

const subjectHint = computed(() => {
  const available = props.subjects.filter((subject) => subject.documentCount > 0)
  if (!available.length) {
    return '知识库暂未返回已收录科目，导入资料后自动出现。'
  }
  return `当前知识库已收录：${available
    .map((subject) => `${subject.name}（${subject.documentCount} 份）`)
    .join('、')}。`
})

const activeCount = computed(() => {
  const filters = props.modelValue
  let count = 0
  if (filters.type !== 'ALL') count += 1
  if (filters.subjectCode !== 'ALL') count += 1
  if (filters.sort !== 'relevance') count += 1
  if (filters.knowledgePointId) count += 1
  return count
})

function patch(next: Partial<SearchFilterValue>): void {
  emit('update:modelValue', { ...props.modelValue, ...next })
}

function reset(): void {
  emit('update:modelValue', {
    type: 'ALL',
    subjectCode: 'ALL',
    sort: 'relevance',
    knowledgePointId: null,
  })
}
</script>

<style scoped>
.filters {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.filters__toggle {
  display: none;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  padding: 0 var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: var(--app-color-surface);
  color: var(--app-color-text);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
}

.filters__panel {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  padding: var(--app-space-4);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: var(--app-color-surface);
}

.filters__group {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.filters__title {
  margin: 0;
  font-size: var(--app-font-size-sm);
  font-weight: 600;
  color: var(--app-color-text-secondary);
}

.filters__chips {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1);
}

.filters__chip {
  min-height: 44px;
  padding: 0 var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: var(--app-color-surface);
  color: var(--app-color-text-secondary);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
}

.filters__chip--active {
  border-color: var(--app-color-primary);
  background: var(--app-color-surface-soft);
  color: var(--app-color-primary-strong);
  font-weight: 600;
}

.filters__chip--active::before {
  content: '✓';
  margin-right: var(--app-space-1);
}

.filters__hint {
  margin: 0;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
  line-height: var(--app-line-height-base);
}

.filters__active-point {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-2);
  padding: var(--app-space-1) var(--app-space-3);
  border-radius: var(--app-radius-md);
  background: var(--app-color-surface-soft);
  color: var(--app-color-text);
  font-size: var(--app-font-size-sm);
}

.filters__clear-point {
  min-height: 44px;
  padding: 0 var(--app-space-2);
  border: none;
  background: none;
  color: var(--app-color-primary);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
}

.filters__reset {
  align-self: flex-start;
  min-height: 44px;
  padding: 0 var(--app-space-3);
  border: none;
  background: none;
  color: var(--app-color-primary);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
}

@media (max-width: 1024px) {
  .filters__toggle {
    display: inline-flex;
  }
}

@media (max-width: 1024px) {
  .filters__panel:not(.filters__panel--open) {
    display: none;
  }
}
</style>
