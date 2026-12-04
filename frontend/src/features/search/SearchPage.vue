<template>
  <div class="search-page" :class="{ 'search-page--results': hasSearched }">
    <header class="search-page__hero" :class="{ 'search-page__hero--compact': hasSearched }">
      <div class="search-page__hero-text">
        <h1 class="search-page__title">资料搜索</h1>
        <p v-if="!hasSearched" class="search-page__sub">搜索已发布的讲义、知识卡和练习题</p>
      </div>

      <SearchBox
        v-model="keyword"
        class="search-page__box"
        :suggestions="suggestions"
        :suggestion-loading="suggestionLoading"
        :submitting="loading"
        @submit="submitSearch"
        @select-suggestion="handleSuggestionSelect"
      />
    </header>

    <SearchLandingState
      v-if="!hasSearched"
      :recent="recent"
      :hot="HOT_SEARCH_KEYWORDS"
      @select="submitSearch"
      @clear-recent="handleClearRecent"
    />

    <section v-else class="search-page__results" aria-label="搜索结果">
      <div class="search-page__layout">
        <aside class="search-page__aside">
          <SearchFilters
            :model-value="filters"
            :knowledge-point-name="knowledgePointName"
            @update:model-value="handleFiltersChange"
          />
        </aside>

        <div class="search-page__main">
          <p class="search-page__summary" role="status" aria-live="polite">
            关键词「{{ activeQuery.q }}」· {{ describeFilters(activeQuery) }} · 本页
            {{ items.length }} 条
          </p>

          <p v-if="spellSuggestion && !loading" class="search-page__spell">
            您是不是要找：
            <button
              type="button"
              class="search-page__spell-link"
              @click="submitSearch(spellSuggestion)"
            >
              {{ spellSuggestion }}
            </button>
          </p>

          <AppEmptyState
            v-if="failure?.kind === 'forbidden'"
            title="没有搜索权限"
            description="当前账号无权使用资料搜索，请联系管理员开通搜索权限。"
          >
            <template #actions>
              <el-button class="search-page__action" @click="goForbidden">查看权限说明</el-button>
            </template>
          </AppEmptyState>

          <AppAsyncState
            v-else
            :loading="loading"
            :loading-rows="4"
            :error="errorText"
            :error-title="errorTitle"
            :empty="isEmpty"
            :empty-title="emptyTitle"
            :empty-description="emptyDescription"
            @retry="retry"
          >
            <template #empty-actions>
              <el-button class="search-page__action" @click="clearFilters">清空筛选</el-button>
              <el-button class="search-page__action" @click="submitSearch(keyword)">重新搜索</el-button>
              <el-button class="search-page__action" type="primary" @click="askAiWithKeyword">问 AI</el-button>
            </template>

            <div class="search-page__body">
              <SearchResultList
                :items="items"
                :page-index="pageIndex"
                :has-more="hasMore"
                :busy="loading"
                @open="openDetail"
                @ask-ai="askAi"
                @prev="goPrev"
                @next="goNext"
              />
            </div>
          </AppAsyncState>
        </div>
      </div>
    </section>

    <SearchResultDrawer v-model="drawerOpen" :item="activeItem" @ask-ai="askAi" />
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppEmptyState from '../../shared/components/AppEmptyState.vue'
import SearchBox from './components/SearchBox.vue'
import SearchResultDrawer from './components/SearchResultDrawer.vue'
import SearchFilters from './SearchFilters.vue'
import SearchLandingState from './SearchLandingState.vue'
import SearchResultList from './SearchResultList.vue'
import { fetchSearch, fetchSuggestions, toSearchFailure } from './search.api'
import {
  HOT_SEARCH_KEYWORDS,
  SEARCH_KEYWORD_MAX,
  SEARCH_SUBJECT_LABELS,
  SEARCH_SUGGESTION_DEBOUNCE,
  SEARCH_SUGGESTION_MIN_LENGTH,
  type SearchFailure,
  type SearchFilterValue,
  type SearchItem,
  type SearchQuery,
  type SuggestionItem,
} from './search.types'
import {
  buildSearchLocation,
  clearRecentSearches,
  describeFilters,
  hasKeyword,
  parseSearchQuery,
  pushRecentSearch,
  readRecentSearches,
  type RawQuery,
} from './search.url'

/**
 * /search 页面（合作契约 §5）
 *
 * - 同一路由切换「搜索首页 / 结果页」，不跳独立结果路由；
 * - URL 是关键词与筛选的唯一来源，刷新和前进后退都能恢复；
 * - 联想 300 ms 防抖 + 至少 2 字符；搜索与联想都用请求序号 + AbortController 丢弃过期响应；
 * - 翻页使用 search_after 游标，本地维护游标栈支持「上一页」。
 */
const route = useRoute()
const router = useRouter()

const activeQuery = ref<SearchQuery>(parseSearchQuery(route.query as RawQuery))
const keyword = ref(activeQuery.value.q)
const recent = ref(readRecentSearches())

const items = ref<SearchItem[]>([])
const loading = ref(false)
const failure = ref<SearchFailure | null>(null)
const spellSuggestion = ref<string | null>(null)
const nextCursor = ref<string | null>(null)
const hasMore = ref(false)
const cursorUsed = ref<string | null>(null)
const cursorStack = ref<(string | null)[]>([])
const pageIndex = ref(0)

const suggestions = ref<SuggestionItem[]>([])
const suggestionLoading = ref(false)
const knowledgePointName = ref('')

const drawerOpen = ref(false)
const activeItem = ref<SearchItem | null>(null)

const hasSearched = computed(() => hasKeyword(activeQuery.value))

const filters = computed<SearchFilterValue>(() => ({
  type: activeQuery.value.type,
  subjectCode: activeQuery.value.subjectCode,
  sort: activeQuery.value.sort,
  knowledgePointId: activeQuery.value.knowledgePointId,
}))

const isEmpty = computed(() => !loading.value && !failure.value && items.value.length === 0)

const emptyTitle = computed(() => `没有找到“${activeQuery.value.q}”的相关资料`)

const emptyDescription = computed(() => {
  const subject = activeQuery.value.subjectCode
  if (subject !== 'ALL') {
    return `当前知识库只收录${SEARCH_SUBJECT_LABELS[subject]}资料，换科目或清空筛选后再试。`
  }
  return '当前知识库收录的是数学一资料，暂未收录 408 内容。'
})

const errorText = computed(() =>
  failure.value && failure.value.kind !== 'forbidden' ? failure.value.message : '',
)

const errorTitle = computed(() => {
  const kind = failure.value?.kind
  if (kind === 'unavailable' || kind === 'indexNotReady') return '搜索暂时不可用'
  if (kind === 'network') return '网络异常'
  if (kind === 'param' || kind === 'cursor') return '搜索条件有误'
  return '搜索失败'
})

let searchSeq = 0
let searchController: AbortController | null = null
let suggestSeq = 0
let suggestController: AbortController | null = null
let suggestTimer: ReturnType<typeof setTimeout> | null = null

function resetPagination(): void {
  cursorStack.value = []
  cursorUsed.value = null
  pageIndex.value = 0
}

function resetResults(): void {
  searchSeq += 1
  searchController?.abort()
  searchController = null
  items.value = []
  failure.value = null
  spellSuggestion.value = null
  nextCursor.value = null
  hasMore.value = false
  loading.value = false
  resetPagination()
}

/** 请求一页结果；cursor 为空即首屏 */
async function runSearch(cursor: string | null, retried = false): Promise<void> {
  const token = (searchSeq += 1)
  searchController?.abort()
  searchController = new AbortController()
  loading.value = true
  failure.value = null

  try {
    const response = await fetchSearch(
      { ...activeQuery.value, cursor },
      { signal: searchController.signal },
    )
    if (token !== searchSeq) return
    items.value = response.items ?? []
    nextCursor.value = response.nextCursor ?? null
    hasMore.value = Boolean(response.hasMore)
    spellSuggestion.value = response.suggestion ?? null
  } catch (error) {
    if (token !== searchSeq) return
    const nextFailure = toSearchFailure(error)
    items.value = []
    nextCursor.value = null
    hasMore.value = false
    spellSuggestion.value = null
    failure.value = nextFailure

    // 契约 §3.4：游标非法时清游标，从第一页重查一次
    if (nextFailure.kind === 'cursor' && cursor !== null && !retried) {
      resetPagination()
      void runSearch(null, true)
      return
    }
  } finally {
    if (token === searchSeq) loading.value = false
  }
}

/** 把 URL 的 query 落到页面状态并触发请求 */
function applyQuery(next: SearchQuery): void {
  activeQuery.value = next
  keyword.value = next.q
  if (!hasKeyword(next)) {
    resetResults()
    return
  }
  resetPagination()
  void runSearch(null)
}

/** 写 URL；目标地址与当前一致时直接本地执行，避免 watch 不触发 */
function navigateQuery(next: SearchQuery): void {
  const location = { path: '/search', query: buildSearchLocation(next) }
  if (router.resolve(location).fullPath === route.fullPath) {
    applyQuery(next)
    return
  }
  void router.push(location)
}

function submitSearch(value: string): void {
  const word = (value || '').trim().slice(0, SEARCH_KEYWORD_MAX)
  if (!word) {
    goLanding()
    return
  }
  recent.value = pushRecentSearch(word)
  navigateQuery({ ...activeQuery.value, q: word, cursor: null })
}

function goLanding(): void {
  keyword.value = ''
  navigateQuery({ ...activeQuery.value, q: '', cursor: null })
}

function handleFiltersChange(next: SearchFilterValue): void {
  if (!hasSearched.value) return
  navigateQuery({ ...activeQuery.value, ...next, cursor: null })
}

function clearFilters(): void {
  knowledgePointName.value = ''
  navigateQuery({
    ...activeQuery.value,
    type: 'ALL',
    subjectCode: 'ALL',
    sort: 'relevance',
    knowledgePointId: null,
    cursor: null,
  })
}

function handleClearRecent(): void {
  recent.value = clearRecentSearches()
}

function goNext(): void {
  if (!hasMore.value || !nextCursor.value || loading.value) return
  cursorStack.value.push(cursorUsed.value)
  cursorUsed.value = nextCursor.value
  pageIndex.value += 1
  void runSearch(cursorUsed.value)
}

function goPrev(): void {
  if (!cursorStack.value.length || loading.value) return
  cursorUsed.value = cursorStack.value.pop() ?? null
  pageIndex.value = Math.max(0, pageIndex.value - 1)
  void runSearch(cursorUsed.value)
}

function retry(): void {
  void runSearch(cursorUsed.value)
}

function openDetail(item: SearchItem): void {
  activeItem.value = item
  drawerOpen.value = true
}

function askAi(item: SearchItem): void {
  void router.push({
    name: 'Chat',
    query: { q: activeQuery.value.q || item.title, source: 'search' },
  })
}

function askAiWithKeyword(): void {
  void router.push({
    name: 'Chat',
    query: { q: activeQuery.value.q, source: 'search' },
  })
}

function goForbidden(): void {
  void router.push({ name: 'Forbidden' })
}

/** 联想：300 ms 防抖 + 至少 2 个字符（契约 §5.2） */
function scheduleSuggestions(value: string): void {
  if (suggestTimer) {
    clearTimeout(suggestTimer)
    suggestTimer = null
  }
  const word = value.trim()
  if (word.length < SEARCH_SUGGESTION_MIN_LENGTH) {
    suggestSeq += 1
    suggestController?.abort()
    suggestions.value = []
    suggestionLoading.value = false
    return
  }

  suggestionLoading.value = true
  suggestTimer = setTimeout(() => {
    suggestTimer = null
    void requestSuggestions(word)
  }, SEARCH_SUGGESTION_DEBOUNCE)
}

async function requestSuggestions(word: string): Promise<void> {
  const token = (suggestSeq += 1)
  suggestController?.abort()
  suggestController = new AbortController()
  try {
    const response = await fetchSuggestions(word, activeQuery.value.subjectCode, {
      signal: suggestController.signal,
    })
    if (token !== suggestSeq) return
    const list = response.items ?? []
    const correction = response.suggestion
    suggestions.value = correction
      ? [
          ...list.filter((item) => item.text !== correction),
          { text: correction, kind: 'CORRECTION' as const },
        ]
      : list
  } catch {
    if (token === suggestSeq) suggestions.value = []
  } finally {
    if (token === suggestSeq) suggestionLoading.value = false
  }
}

function handleSuggestionSelect(item: SuggestionItem): void {
  const pointId =
    item.kind === 'KNOWLEDGE_POINT' && item.knowledgePointId ? item.knowledgePointId : null
  if (pointId) knowledgePointName.value = item.text
  recent.value = pushRecentSearch(item.text)
  navigateQuery({
    ...activeQuery.value,
    q: item.text.trim(),
    knowledgePointId: pointId ?? activeQuery.value.knowledgePointId,
    cursor: null,
  })
}

watch(keyword, (value) => {
  if (value.trim() === activeQuery.value.q.trim()) return
  scheduleSuggestions(value)
})

watch(
  () => route.query,
  (raw) => {
    const next = parseSearchQuery(raw as RawQuery)
    const same =
      next.q === activeQuery.value.q &&
      next.type === activeQuery.value.type &&
      next.subjectCode === activeQuery.value.subjectCode &&
      next.sort === activeQuery.value.sort &&
      next.knowledgePointId === activeQuery.value.knowledgePointId
    if (same) return
    applyQuery(next)
  },
)

onBeforeUnmount(() => {
  searchSeq += 1
  suggestSeq += 1
  searchController?.abort()
  suggestController?.abort()
  if (suggestTimer) clearTimeout(suggestTimer)
})

// 刷新进入 /search?q=... 时立即拉一次结果
if (hasSearched.value) {
  void runSearch(null)
}
</script>

<style scoped>
.search-page {
  max-width: var(--app-content-max);
  margin: 0 auto;
  padding: var(--app-space-4) 0 var(--app-space-8);
}

.search-page__hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--app-space-3);
  padding: var(--app-space-12) var(--app-space-4) var(--app-space-4);
  text-align: center;
}

.search-page__hero--compact {
  align-items: stretch;
  padding: 0 0 var(--app-space-4);
  text-align: left;
}

.search-page__hero-text {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
}

.search-page--results .search-page__hero-text {
  flex-direction: row;
  align-items: baseline;
  gap: var(--app-space-2);
}

.search-page__title {
  margin: 0;
  font-size: var(--app-font-size-xl);
  font-weight: 600;
  color: var(--app-color-text);
}

.search-page--results .search-page__title {
  font-size: var(--app-font-size-lg);
}

.search-page__sub {
  margin: 0;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
}

.search-page__box {
  width: 100%;
  max-width: 640px;
}

.search-page--results .search-page__box {
  max-width: none;
}

.search-page__results {
  padding: 0 var(--app-space-4);
}

.search-page__layout {
  display: grid;
  gap: var(--app-space-4);
}

.search-page__aside {
  min-width: 0;
}

.search-page__main {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

.search-page__summary {
  margin: 0;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);}

.search-page__body {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.search-page__spell {
  margin: 0;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.search-page__spell-link {
  padding: 0 var(--app-space-1);
  border: none;
  background: none;
  color: var(--app-color-primary);
  font-size: var(--app-font-size-sm);
  text-decoration: underline;
  cursor: pointer;
}

@media (min-width: 1025px) {
  .search-page__layout {
    grid-template-columns: 264px minmax(0, 1fr);
    align-items: start;
  }

  .search-page__aside {
    position: sticky;
    top: var(--app-space-4);
  }
}

@media (max-width: 640px) {
  .search-page__hero {
    padding: var(--app-space-6) 0 var(--app-space-2);
  }

  .search-page--results .search-page__hero-text {
    flex-direction: column;
    align-items: flex-start;
    gap: 0;
  }
}

/* 契约 §5.10：可点击区域不小于 44px */
.search-page__action {
  min-height: 44px;
  padding: 0 var(--app-space-5);
}
</style>
