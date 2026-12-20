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
      :subjects="subjects"
      @select="submitSearch"
      @select-subject="handleSubjectSelect"
      @clear-recent="handleClearRecent"
    />

    <section v-else class="search-page__results" aria-label="搜索结果">
      <div class="search-page__layout">
        <aside class="search-page__aside">
          <SearchFilters
            :model-value="filters"
            :knowledge-point-name="knowledgePointName"
            :subjects="subjects"
            @update:model-value="handleFiltersChange"
          />
        </aside>

        <div class="search-page__main">
          <p class="search-page__summary" role="status" aria-live="polite">
            {{ summaryText }} · 本页 {{ items.length }} 条
          </p>

          <p
            v-if="
              spellSuggestion &&
              !autoCorrected &&
              spellSuggestion !== activeQuery.q.trim() &&
              !loading
            "
            class="search-page__spell"
            role="status"
          >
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
                :page="pageIndex"
                :has-more="hasMore"
                :busy="loading"
                @open="openDetail"
                @ask-ai="askAi"
                @select-knowledge-point="handleKnowledgePointSelect"
                @prev="goPrev"
                @next="goNext"
              />
            </div>
          </AppAsyncState>
        </div>
      </div>
    </section>

    <SearchResultDrawer
      v-model="drawerOpen"
      :item="activeItem"
      @ask-ai="askAi"
      @select-knowledge-point="handleKnowledgePointSelect"
    />
  </div>
</template>

<script setup lang="ts">
// [精读] 所属任务：全文检索（前端搜索页，也就是侧栏「资料」/learn/docs 对应的真实页面）。
// [精读] 页面职责：一个组件同时承担搜索首页与结果页；负责 URL query ↔ 页面状态同步、调用 /search、/search/suggestions、/search/subjects、游标翻页、筛选、结果抽屉。
// [精读] 核心状态：activeQuery（已生效并写入 URL 的查询）、keyword（输入框草稿，不同步生效直到提交）、cursorStack（上一页游标栈，因为 search_after 只能向后翻）、spellSuggestion/autoCorrected（服务端纠错结果）。
// [精读] 请求竞态处理：搜索与联想各用一个自增序号 + AbortController，响应回来若序号不是最新直接丢弃，避免慢请求覆盖新结果。
// [精读] 易混：URL 才是查询条件的唯一来源（刷新/前进后退可恢复）；直接改 keyword 不会触发搜索，必须经 submitSearch → navigateQuery → URL 变化 → applyQuery → runSearch。
// [精读] 边界：结果卡片点击只打开详情抽屉（抽屉内提示去知识库看全文）；“问 AI”只带 q/source 跳到 /learn/qa，当前 ChatPage 未读取该 query。
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppEmptyState from '../../shared/components/AppEmptyState.vue'
import SearchBox from './components/SearchBox.vue'
import SearchResultDrawer from './components/SearchResultDrawer.vue'
import SearchFilters from './SearchFilters.vue'
import SearchLandingState from './SearchLandingState.vue'
import SearchResultList from './SearchResultList.vue'
import { fetchSearch, fetchSubjects, fetchSuggestions, toSearchFailure } from './search.api'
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
  type SearchSubjectCode,
  type SearchSubjectOption,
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
 * - URL 是关键词、筛选与分页位置的唯一来源：游标写进 URL，刷新和分享都能回到同一页；
 * - 联想 300 ms 防抖 + 至少 2 字符；搜索与联想都用请求序号 + AbortController 丢弃过期响应；
 * - 「按科目浏览」「知识点筛选」都是真实可点的闭环，科目可用性由后端 /search/subjects 决定。
 */
const route = useRoute()
const router = useRouter()

const activeQuery = ref<SearchQuery>(parseSearchQuery(route.query as RawQuery))
const keyword = ref(activeQuery.value.q)
const recent = ref(readRecentSearches())
const subjects = ref<SearchSubjectOption[]>([])

const items = ref<SearchItem[]>([])
const loading = ref(false)
const failure = ref<SearchFailure | null>(null)
const spellSuggestion = ref<string | null>(null)
const autoCorrected = ref(false)
const nextCursor = ref<string | null>(null)
const hasMore = ref(false)
const cursorStack = ref<(string | null)[]>([])

const suggestions = ref<SuggestionItem[]>([])
const suggestionLoading = ref(false)
const knowledgePointName = ref('')

const drawerOpen = ref(false)
const activeItem = ref<SearchItem | null>(null)

const hasSearched = computed(() => hasKeyword(activeQuery.value))
const pageIndex = computed(() => Math.max(1, activeQuery.value.page ?? 1))

const filters = computed<SearchFilterValue>(() => ({
  type: activeQuery.value.type,
  subjectCode: activeQuery.value.subjectCode,
  sort: activeQuery.value.sort,
  knowledgePointId: activeQuery.value.knowledgePointId,
}))

const summaryText = computed(() => {
  const query = activeQuery.value
  const parts: string[] = []
  if (query.q.trim()) {
    parts.push(`关键词「${query.q}」`)
  } else if (query.subjectCode !== 'ALL') {
    parts.push(`按科目浏览「${SEARCH_SUBJECT_LABELS[query.subjectCode]}」`)
  }
  parts.push(describeFilters(query))
  if (knowledgePointName.value) parts.push(`知识点「${knowledgePointName.value}」`)
  return parts.join(' · ')
})

const isEmpty = computed(() => !loading.value && !failure.value && items.value.length === 0)

const emptyTitle = computed(() =>
  activeQuery.value.q.trim()
    ? `没有找到“${activeQuery.value.q}”的相关资料`
    : `该科目下还没有可搜索的资料`,
)

const emptyDescription = computed(() => {
  const query = activeQuery.value
  if (query.subjectCode !== 'ALL') {
    const subject = subjects.value.find((item) => item.code === query.subjectCode)
    if (subject && subject.documentCount === 0) {
      return `${subject.name}暂时没有可浏览的资料，可以换一个科目或关键词。`
    }
  }
  const available = subjects.value.filter((item) => item.documentCount > 0)
  const scope = available.length
    ? `知识库当前收录：${available.map((item) => `${item.name}（${item.documentCount} 份）`).join('、')}`
    : '当前没有可浏览的资料'
  return `${scope}。换关键词或清空筛选后再试。`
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
let subjectController: AbortController | null = null

function resetResults(): void {
  searchSeq += 1
  searchController?.abort()
  searchController = null
  items.value = []
  failure.value = null
  spellSuggestion.value = null
  autoCorrected.value = false
  nextCursor.value = null
  hasMore.value = false
  loading.value = false
  cursorStack.value = []
}

// [精读] 搜索请求唯一入口：token 机制丢弃过期响应；自动纠错标记、纠错建议词都来自后端响应（suggestion/autoCorrected）；若后端报 cursor 非法，清空游标栈从第一页自动重查一次（retried 防死循环）。
/** 请求一页结果；cursor 为空即首屏 */
async function runSearch(cursor: string | null, retried = false): Promise<void> {
  const token = (searchSeq += 1)
  searchController?.abort()
  searchController = new AbortController()
  loading.value = true
  failure.value = null
  autoCorrected.value = false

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
    const corrected = Boolean(response.autoCorrected)
    autoCorrected.value = corrected
  } catch (error) {
    if (token !== searchSeq) return
    const nextFailure = toSearchFailure(error)
    items.value = []
    nextCursor.value = null
    hasMore.value = false
    spellSuggestion.value = null
    autoCorrected.value = false
    failure.value = nextFailure

    // 契约 §3.4：游标非法时清游标，从第一页重查一次
    if (nextFailure.kind === 'cursor' && cursor !== null && !retried) {
      cursorStack.value = []
      void runSearch(null, true)
      return
    }
  } finally {
    if (token === searchSeq) loading.value = false
  }
}

// [精读] URL → 页面状态：无关键词时回到落地页（按科目浏览除外），有关键词才发起搜索；翻页时 cursor 来自 URL。
/** 把 URL 的 query 落到页面状态并触发请求 */
function applyQuery(next: SearchQuery): void {
  activeQuery.value = next
  keyword.value = next.q
  if (!hasKeyword(next)) {
    resetResults()
    return
  }
  void runSearch(next.cursor ?? null)
}

// [精读] 页面写 URL 的统一出口：条件没变时直接本地 applyQuery（watch 不会触发），变了才 router.push，之后由 watch(route.query) 驱动搜索。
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
  if (!word && activeQuery.value.subjectCode === 'ALL') {
    goLanding()
    return
  }
  if (word) recent.value = pushRecentSearch(word)
  cursorStack.value = []
  navigateQuery({ ...activeQuery.value, q: word, autoCorrect: true, cursor: null, page: 1 })
}

function goLanding(): void {
  keyword.value = ''
  cursorStack.value = []
  navigateQuery({
    ...activeQuery.value,
    q: '',
    autoCorrect: true,
    subjectCode: 'ALL',
    knowledgePointId: null,
    cursor: null,
    page: 1,
  })
}

/** 首页「按科目浏览」：直接把科目写进筛选并列出该科目全部资料 */
function handleSubjectSelect(subject: SearchSubjectCode): void {
  knowledgePointName.value = ''
  cursorStack.value = []
  navigateQuery({
    ...activeQuery.value,
    autoCorrect: true,
    subjectCode: subject,
    knowledgePointId: null,
    cursor: null,
    page: 1,
  })
}

/** 结果卡/抽屉里的知识点：有 id 走 knowledgePointId 筛选，没有 id 时退化为按名称搜索 */
function handleKnowledgePointSelect(id: number | null, name: string): void {
  cursorStack.value = []
  if (id) {
    knowledgePointName.value = name
    navigateQuery({
      ...activeQuery.value,
      knowledgePointId: id,
      cursor: null,
      page: 1,
    })
    return
  }
  knowledgePointName.value = ''
  navigateQuery({
    ...activeQuery.value,
    q: name,
    knowledgePointId: null,
    cursor: null,
    page: 1,
  })
}

function handleFiltersChange(next: SearchFilterValue): void {
  if (!hasSearched.value) {
    handleSubjectSelect(next.subjectCode)
    return
  }
  if (next.knowledgePointId === null) knowledgePointName.value = ''
  cursorStack.value = []
  navigateQuery({ ...activeQuery.value, ...next, cursor: null, page: 1 })
}

function clearFilters(): void {
  knowledgePointName.value = ''
  cursorStack.value = []
  navigateQuery({
    ...activeQuery.value,
    type: 'ALL',
    subjectCode: 'ALL',
    sort: 'relevance',
    knowledgePointId: null,
    cursor: null,
    page: 1,
  })
}

function handleClearRecent(): void {
  recent.value = clearRecentSearches()
}

// [精读] 下一页：把“当前页所依据的游标”压入 cursorStack，带上 nextCursor 写回 URL；因为 search_after 不能反向，只能靠栈回退。
function goNext(): void {
  if (!hasMore.value || !nextCursor.value || loading.value) return
  cursorStack.value.push(activeQuery.value.cursor ?? null)
  navigateQuery({
    ...activeQuery.value,
    cursor: nextCursor.value,
    page: pageIndex.value + 1,
  })
}

// [精读] 上一页：从 cursorStack 弹出上一页游标（空表示第 1 页），用它重新查；栈空时不可再回退。
function goPrev(): void {
  if (loading.value || pageIndex.value <= 1) return
  const previousCursor = cursorStack.value.length ? cursorStack.value.pop() ?? null : null
  navigateQuery({
    ...activeQuery.value,
    cursor: previousCursor,
    page: previousCursor ? Math.max(1, pageIndex.value - 1) : 1,
  })
}

function retry(): void {
  void runSearch(activeQuery.value.cursor ?? null)
}

function openDetail(item: SearchItem): void {
  activeItem.value = item
  drawerOpen.value = true
}

// [精读] 跳答疑：只传 query.q 与 source=search，不直接调用聊天接口；注意 ChatPage 目前未消费这两个参数，此按钮目前仅完成页面跳转。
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

/** 已收录科目以后端为准，前端只负责展示 */
async function loadSubjects(): Promise<void> {
  subjectController?.abort()
  subjectController = new AbortController()
  try {
    const response = await fetchSubjects({ signal: subjectController.signal })
    subjects.value = response.subjects ?? []
  } catch {
    subjects.value = []
  }
}

// [精读] 联想防抖：输入 <2 个字符不发请求；300ms 内连续输入只保留最后一次；token 机制与 AbortController 丢弃过期联想响应；纠错项由后端排在第一位，前端不再自造。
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
    // 纠错项由后端排在 items 第一位（kind=CORRECTION），前端不再自己拼一条，
    // 否则会和后端的纠正项重复，而且高亮只能靠前端猜。
    suggestions.value = response.items ?? []
  } catch {
    if (token === suggestSeq) suggestions.value = []
  } finally {
    if (token === suggestSeq) suggestionLoading.value = false
  }
}

// [精读] 点联想项：知识点联想会附带 knowledgePointId 直接变成筛选条件；非知识点联想（资料/纠错）不带知识点，清空旧知识点筛选避免条件残留；写入最近搜索（localStorage），清空游标栈后回到第 1 页。
function handleSuggestionSelect(item: SuggestionItem): void {
  const pointId =
    item.kind === 'KNOWLEDGE_POINT' && item.knowledgePointId ? item.knowledgePointId : null
  knowledgePointName.value = pointId ? item.text : ''
  recent.value = pushRecentSearch(item.text)
  cursorStack.value = []
  navigateQuery({
    ...activeQuery.value,
    q: item.text.trim(),
    autoCorrect: true,
    knowledgePointId: pointId,
    cursor: null,
    page: 1,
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
      next.autoCorrect === activeQuery.value.autoCorrect &&
      next.type === activeQuery.value.type &&
      next.subjectCode === activeQuery.value.subjectCode &&
      next.sort === activeQuery.value.sort &&
      next.knowledgePointId === activeQuery.value.knowledgePointId &&
      (next.cursor ?? null) === (activeQuery.value.cursor ?? null) &&
      (next.page ?? 1) === (activeQuery.value.page ?? 1)
    if (same) return
    applyQuery(next)
  },
)

onMounted(() => {
  void loadSubjects()
})

onBeforeUnmount(() => {
  searchSeq += 1
  suggestSeq += 1
  searchController?.abort()
  suggestController?.abort()
  subjectController?.abort()
  if (suggestTimer) clearTimeout(suggestTimer)
})

// 刷新进入 /search?q=...&cursor=... 时按 URL 上的分页位置恢复
if (hasSearched.value) {
  void runSearch(activeQuery.value.cursor ?? null)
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
  color: var(--app-color-text-secondary);
}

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
