<template>
  <div class="search-page">
    <section class="search-page__hero" :class="{ 'search-page__hero--compact': hasSearched }">
      <h1 class="search-page__title">全文搜索</h1>
      <p class="search-page__sub">在知识库、题库与学习计划中查找内容</p>

      <AppSearchInput
        v-model="keyword"
        class="search-page__input"
        placeholder="搜索知识点、题目或学习计划"
        :maxlength="60"
        :debounce="0"
        @search="handleSearch"
      />

      <p class="search-page__notice">演示数据：后端搜索接口就绪前，结果来自本地样例</p>

      <div v-if="!hasSearched" class="search-page__suggest">
        <div v-if="history.length" class="search-page__group">
          <div class="search-page__group-head">
            <span class="search-page__group-title">最近搜索</span>
            <button class="search-page__clear" type="button" @click="clearHistory">清空</button>
          </div>
          <div class="search-page__tags">
            <button
              v-for="item in history"
              :key="item"
              class="search-page__tag"
              type="button"
              @click="runSearch(item)"
            >
              {{ item }}
            </button>
          </div>
        </div>

        <div class="search-page__group">
          <span class="search-page__group-title">热门搜索</span>
          <div class="search-page__tags">
            <button
              v-for="item in HOT_KEYWORDS"
              :key="item"
              class="search-page__tag"
              type="button"
              @click="runSearch(item)"
            >
              {{ item }}
            </button>
          </div>
        </div>
      </div>
    </section>

    <section v-if="hasSearched" class="search-page__results">
      <div class="search-page__toolbar">
        <p class="search-page__summary">
          共 {{ filtered.length }} 条结果
          <span v-if="keyword.trim()">，关键词「{{ keyword.trim() }}」</span>
        </p>
        <div class="search-page__filters">
          <button
            v-for="item in FILTERS"
            :key="item.value"
            class="search-page__filter"
            :class="{ 'search-page__filter--active': activeType === item.value }"
            type="button"
            :aria-pressed="activeType === item.value"
            @click="activeType = item.value"
          >
            {{ item.label }}
          </button>
        </div>
      </div>

      <AppAsyncState
        :loading="loading"
        :loading-rows="4"
        :error="errorMessage"
        :empty="!filtered.length"
        empty-title="没有找到相关内容"
        empty-description="换一个关键词，或减少筛选条件再试一次"
        @retry="rerun"
      >
        <template #empty-actions>
          <el-button size="small" @click="handleReset">重新搜索</el-button>
        </template>

        <div class="search-page__list">
          <AppSectionCard
            v-for="hit in filtered"
            :key="hit.id"
            class="search-page__card"
          >
            <div class="search-page__card-head">
              <h2 class="search-page__card-title">
                <template v-for="(segment, index) in segments(hit.title, keyword)" :key="index">
                  <mark v-if="segment.hit" class="search-page__hl">{{ segment.text }}</mark>
                  <template v-else>{{ segment.text }}</template>
                </template>
              </h2>
              <AppStatusTag :type="TYPE_TAG[hit.type]">{{ TYPE_LABEL[hit.type] }}</AppStatusTag>
            </div>

            <p class="search-page__card-summary">
              <template v-for="(segment, index) in segments(hit.summary, keyword)" :key="index">
                <mark v-if="segment.hit" class="search-page__hl">{{ segment.text }}</mark>
                <template v-else>{{ segment.text }}</template>
              </template>
            </p>

            <p class="search-page__card-meta">{{ hit.source }} · 更新于 {{ hit.updatedAt }}</p>
          </AppSectionCard>
        </div>
      </AppAsyncState>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import AppStatusTag from '../../shared/components/AppStatusTag.vue'
import AppSearchInput from '../../shared/components/AppSearchInput.vue'
import { HOT_KEYWORDS, searchLocal } from './search.mock'
import type { SearchFilterOption, SearchHit, SearchHitType } from './types'

const HISTORY_KEY = 'sa_search_history'
const HISTORY_MAX = 8

const FILTERS: SearchFilterOption[] = [
  { value: 'all', label: '全部' },
  { value: 'kb', label: '知识库' },
  { value: 'question', label: '题库' },
  { value: 'plan', label: '学习计划' },
]

const TYPE_LABEL: Record<SearchHitType, string> = {
  kb: '知识库',
  question: '题库',
  plan: '学习计划',
}

const TYPE_TAG: Record<SearchHitType, 'info' | 'success' | 'warning'> = {
  kb: 'info',
  question: 'success',
  plan: 'warning',
}

const keyword = ref('')
const activeType = ref<SearchFilterOption['value']>('all')
const results = ref<SearchHit[]>([])
const loading = ref(false)
const errorMessage = ref('')
const hasSearched = ref(false)
const history = ref<string[]>(readHistory())

const filtered = computed(() =>
  activeType.value === 'all'
    ? results.value
    : results.value.filter((hit) => hit.type === activeType.value),
)

function readHistory(): string[] {
  try {
    const raw = localStorage.getItem(HISTORY_KEY)
    const list: unknown = raw ? JSON.parse(raw) : []
    if (!Array.isArray(list)) return []
    return list.filter((item): item is string => typeof item === 'string').slice(0, HISTORY_MAX)
  } catch {
    return []
  }
}

function pushHistory(word: string): void {
  history.value = [word, ...history.value.filter((item) => item !== word)].slice(0, HISTORY_MAX)
  localStorage.setItem(HISTORY_KEY, JSON.stringify(history.value))
}

function clearHistory(): void {
  history.value = []
  localStorage.removeItem(HISTORY_KEY)
}

async function performSearch(raw: string): Promise<void> {
  const word = raw.trim()
  if (!word) return

  keyword.value = word
  pushHistory(word)
  hasSearched.value = true
  activeType.value = 'all'
  loading.value = true
  errorMessage.value = ''

  try {
    results.value = await searchLocal(word)
  } catch (error) {
    results.value = []
    errorMessage.value = error instanceof Error ? error.message : '搜索失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function handleSearch(value: string): void {
  void performSearch(value)
}

function runSearch(word: string): void {
  void performSearch(word)
}

function rerun(): void {
  void performSearch(keyword.value)
}

function handleReset(): void {
  keyword.value = ''
  results.value = []
  errorMessage.value = ''
  activeType.value = 'all'
  hasSearched.value = false
}

interface TextSegment {
  text: string
  hit: boolean
}

/** 把命中关键词的片段切出来，交给模板渲染，避免 v-html */
function segments(text: string, word: string): TextSegment[] {
  const query = word.trim()
  if (!query) return [{ text, hit: false }]

  const lowerText = text.toLowerCase()
  const lowerQuery = query.toLowerCase()
  const parts: TextSegment[] = []
  let cursor = 0
  let index = lowerText.indexOf(lowerQuery)

  while (index !== -1) {
    if (index > cursor) parts.push({ text: text.slice(cursor, index), hit: false })
    parts.push({ text: text.slice(index, index + query.length), hit: true })
    cursor = index + query.length
    index = lowerText.indexOf(lowerQuery, cursor)
  }

  if (cursor < text.length) parts.push({ text: text.slice(cursor), hit: false })
  return parts
}
</script>

<style scoped>
.search-page {
  max-width: var(--app-content-max);
  margin: 0 auto;
}

.search-page__hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--app-space-3);
  min-height: 56vh;
  padding: var(--app-space-12) var(--app-space-4) var(--app-space-8);
  text-align: center;
}

.search-page__hero--compact {
  min-height: 0;
  padding: var(--app-space-6) 0 var(--app-space-4);
  align-items: flex-start;
  text-align: left;
}

.search-page__title {
  margin: 0;
  font-size: var(--app-font-size-xl);
  font-weight: 600;
  color: var(--app-color-text);
}

.search-page__hero--compact .search-page__title {
  font-size: var(--app-font-size-lg);
}

.search-page__sub {
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
}

.search-page__hero .search-page__input {
  width: 100%;
  max-width: 640px;
  margin-top: var(--app-space-2);
}

.search-page__input :deep(.el-input__inner) {
  height: 40px;
  font-size: var(--app-font-size-md);
}

.search-page__notice {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.search-page__suggest {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  width: 100%;
  max-width: 640px;
  margin-top: var(--app-space-4);
  text-align: left;
}

.search-page__group {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.search-page__group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.search-page__group-title {
  font-size: var(--app-font-size-sm);
  font-weight: 600;
  color: var(--app-color-text-secondary);
}

.search-page__clear {
  padding: 0;
  border: none;
  background: none;
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-xs);
  cursor: pointer;
}

.search-page__clear:hover {
  color: var(--app-color-primary);
}

.search-page__tags {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}

.search-page__tag {
  padding: var(--app-space-1) var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: var(--app-color-surface);
  color: var(--app-color-text-secondary);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
  transition:
    border-color var(--app-motion-fast) var(--app-ease-standard),
    color var(--app-motion-fast) var(--app-ease-standard);
}

.search-page__tag:hover {
  border-color: var(--el-color-primary-light-5);
  color: var(--app-color-primary);
}

.search-page__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-3);
  flex-wrap: wrap;
  margin-bottom: var(--app-space-4);
  padding: var(--app-space-2) var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: var(--app-color-surface-soft);
}

.search-page__summary {
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.search-page__filters {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1);
}

.search-page__filter {
  padding: var(--app-space-1) var(--app-space-3);
  border: var(--app-border-width) solid transparent;
  border-radius: var(--app-radius-sm);
  background: transparent;
  color: var(--app-color-text-secondary);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
  transition:
    background-color var(--app-motion-fast) var(--app-ease-standard),
    border-color var(--app-motion-fast) var(--app-ease-standard),
    color var(--app-motion-fast) var(--app-ease-standard);
}

.search-page__filter:hover {
  background: var(--app-color-surface);
}

.search-page__filter--active {
  border-color: var(--app-color-border);
  background: var(--app-color-surface);
  color: var(--app-color-primary);
  font-weight: 600;
}

.search-page__list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.search-page__card:hover {
  border-color: var(--el-color-primary-light-7);
}

.search-page__card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--app-space-3);
}

.search-page__card-title {
  margin: 0;
  font-size: var(--app-font-size-md);
  font-weight: 600;
  color: var(--app-color-text);
}

.search-page__card-summary {
  margin-top: var(--app-space-2);
  font-size: var(--app-font-size-sm);
  line-height: var(--app-line-height-base);
  color: var(--app-color-text-secondary);
}

.search-page__card-meta {
  margin-top: var(--app-space-2);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.search-page__hl {
  padding: 0 2px;
  border-radius: var(--app-radius-sm);
  background: var(--app-color-accent);
  color: inherit;
}

@media (max-width: 640px) {
  .search-page__hero {
    min-height: 44vh;
    padding: var(--app-space-8) 0 var(--app-space-6);
  }

  .search-page__toolbar {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
