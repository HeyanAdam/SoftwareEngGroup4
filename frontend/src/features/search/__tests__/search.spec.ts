// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { nextTick } from 'vue'
import { ApiError } from '../../../shared/api/request'
import SearchPage from '../SearchPage.vue'
import SearchBox from '../components/SearchBox.vue'
import { sanitizeHighlight } from '../search.highlight'
import {
  buildSearchLocation,
  parseSearchQuery,
  pushRecentSearch,
  readRecentSearches,
} from '../search.url'
import type { SearchItem, SearchResponse, SuggestionItem } from '../search.types'

vi.mock('../search.api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../search.api')>()
  return {
    ...actual,
    fetchSearch: vi.fn(),
    fetchSuggestions: vi.fn(),
    fetchSubjects: vi.fn(),
  }
})

import { fetchSearch, fetchSubjects, fetchSuggestions } from '../search.api'

const fetchSearchMock = vi.mocked(fetchSearch)
const fetchSuggestionsMock = vi.mocked(fetchSuggestions)
const fetchSubjectsMock = vi.mocked(fetchSubjects)

const lecture: SearchItem = {
  id: 'material:12:3',
  resultType: 'LECTURE',
  title: '拉格朗日中值定理及应用',
  titleHighlight: '<em>拉格朗日</em>中值定理及应用',
  snippet: '存在一点使<em>拉格朗日</em>中值定理成立，可用来证明不等式。',
  subjectCode: 'MATH1',
  subjectName: '数学一',
  docId: 12,
  chunkId: 3,
  pageNo: 12,
  knowledgePointNames: ['拉格朗日中值定理'],
  knowledgePointIds: [6001],
  score: 8.61,
  updatedAt: '2026-11-30T10:30:00+08:00',
}

const question: SearchItem = {
  id: 'question:101',
  resultType: 'QUESTION',
  title: '下列函数满足定理条件的是',
  titleHighlight: '下列函数满足定理条件的是',
  snippet: '考查闭区间连续与开区间可导两个前提。',
  subjectCode: 'MATH1',
  subjectName: '数学一',
  docId: null,
  chunkId: null,
  pageNo: null,
  knowledgePointNames: ['拉格朗日中值定理'],
  score: 6.98,
  updatedAt: '2026-11-28T09:00:00+08:00',
  questionId: 101,
  difficulty: 'MEDIUM',
}

const limitItem: SearchItem = {
  id: 'material:3:1',
  resultType: 'LECTURE',
  title: '极限的计算：等价无穷小替换',
  titleHighlight: '极限的计算：等价无穷小替换',
  snippet: '乘除结构可直接替换，加减结构需谨慎。',
  subjectCode: 'MATH1',
  subjectName: '数学一',
  docId: 3,
  chunkId: 1,
  pageNo: 2,
  knowledgePointNames: ['极限的计算'],
  score: 2.88,
  updatedAt: '2026-11-18T09:15:00+08:00',
}

function response(overrides: Partial<SearchResponse> = {}): SearchResponse {
  return {
    items: [lecture, question],
    nextCursor: null,
    hasMore: false,
    suggestion: null,
    effectiveQuery: '',
    autoCorrected: false,
    ...overrides,
  }
}

const ChatStub = { template: '<div class="chat-stub">{{ $route.query.q }}</div>' }
const ForbiddenStub = { template: '<div class="forbidden-stub">403</div>' }

function createTestRouter(): Router {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/search', name: 'Search', component: SearchPage },
      { path: '/chat', name: 'Chat', component: ChatStub },
      { path: '/403', name: 'Forbidden', component: ForbiddenStub },
    ],
  })
}

let router: Router
let wrapper: VueWrapper | null = null

async function mountPage(path: string): Promise<VueWrapper> {
  router = createTestRouter()
  await router.push(path)
  await router.isReady()
  wrapper = mount(SearchPage, { global: { plugins: [router, ElementPlus] } })
  await flushPromises()
  return wrapper
}

function findButton(text: string) {
  const target = wrapper!.findAll('button').find((node) => node.text().trim() === text)
  if (!target) throw new Error(`未找到按钮：${text}`)
  return target
}

/** fake timer 环境下的微任务刷新（flushPromises 依赖真实 setTimeout） */
async function tick(times = 3): Promise<void> {
  for (let index = 0; index < times; index += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
  fetchSearchMock.mockResolvedValue(response())
  fetchSubjectsMock.mockResolvedValue({
    subjects: [
      { code: 'MATH1', name: '数学一', documentCount: 9 },
      { code: 'CS408', name: '计算机 408', documentCount: 0 },
    ],
  })
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  vi.useRealTimers()
  localStorage.clear()
})

describe('URL 状态', () => {
  it('去掉关键词首尾空格并把非法枚举回落为默认值', () => {
    const query = parseSearchQuery({
      q: '  拉格朗日  ',
      type: 'UNKNOWN',
      subjectCode: 'CS999',
      sort: 'difficulty',
      size: '80',
      knowledgePointId: '0',
      autoCorrect: 'false',
    })

    expect(query.q).toBe('拉格朗日')
    expect(query.type).toBe('ALL')
    expect(query.subjectCode).toBe('ALL')
    expect(query.sort).toBe('difficulty')
    expect(query.size).toBe(50)
    expect(query.knowledgePointId).toBeNull()
    expect(query.cursor).toBeNull()
    expect(query.autoCorrect).toBe(false)
  })

  it('写入 URL 时省略默认值', () => {
    const location = buildSearchLocation({
      q: '拉格朗日',
      type: 'LECTURE',
      subjectCode: 'ALL',
      knowledgePointId: null,
      sort: 'relevance',
      cursor: 'abc',
      size: 20,
    })

    expect(location).toEqual({ q: '拉格朗日', type: 'LECTURE', cursor: 'abc' })
  })

  it('原词搜索关闭自动纠错时写入 URL，默认自动纠错不写冗余参数', () => {
    const base = {
      q: '中直定理',
      type: 'ALL' as const,
      subjectCode: 'ALL' as const,
      knowledgePointId: null,
      sort: 'relevance' as const,
      cursor: null,
      size: 20,
    }

    expect(buildSearchLocation({ ...base, autoCorrect: false })).toEqual({
      q: '中直定理',
      autoCorrect: 'false',
    })
    expect(buildSearchLocation({ ...base, autoCorrect: true })).toEqual({ q: '中直定理' })
  })

  it('最近搜索去重并置顶，最多 8 条', () => {
    for (let index = 1; index <= 9; index += 1) pushRecentSearch(`词${index}`)
    pushRecentSearch('词5')

    const list = readRecentSearches()
    expect(list[0]).toBe('词5')
    expect(list).toHaveLength(8)
  })
})

describe('高亮清洗', () => {
  it('只保留 <em>，清掉脚本与事件属性', () => {
    const dirty =
      '<em>拉格朗日</em><script>alert(1)</script><img src=x onerror="alert(2)"><b>粗体</b>'
    const safe = sanitizeHighlight(dirty)

    expect(safe).toContain('<em>拉格朗日</em>')
    expect(safe).not.toContain('<script')
    expect(safe).not.toContain('<img')
    expect(safe).not.toContain('onerror')
    expect(safe).not.toContain('<b>')
    expect(safe).toContain('粗体')
  })

  it('相邻分词高亮合并成一个连续短语', () => {
    expect(sanitizeHighlight('<em>中值</em><em>定理</em>')).toBe('<em>中值定理</em>')
  })
})

describe('搜索页状态', () => {
  it('无关键词时进入搜索首页，且不发结果请求', async () => {
    const page = await mountPage('/search')

    expect(page.text()).toContain('资料搜索')
    expect(page.text()).toContain('热门搜索')
    expect(page.text()).toContain('拉格朗日中值定理')
    expect(fetchSearchMock).not.toHaveBeenCalled()
  })

  it('有关键词时展示结果并按契约传参、渲染服务端高亮', async () => {
    const page = await mountPage('/search?q=拉格朗日')

    expect(fetchSearchMock).toHaveBeenCalledTimes(1)
    expect(fetchSearchMock.mock.calls[0][0]).toMatchObject({
      q: '拉格朗日',
      type: 'ALL',
      subjectCode: 'ALL',
      sort: 'relevance',
      cursor: null,
      size: 20,
    })
    expect(page.findAll('.highlight-text em').length).toBeGreaterThan(0)
    expect(page.text()).toContain('数学一')
  })

  it('刷新后恢复 URL 上的筛选与排序', async () => {
    await mountPage('/search?q=拉格朗日&type=QUESTION&subjectCode=MATH1&sort=updatedAt')

    expect(fetchSearchMock.mock.calls[0][0]).toMatchObject({
      type: 'QUESTION',
      subjectCode: 'MATH1',
      sort: 'updatedAt',
    })
  })

  it('无结果时给出关键词、收录范围与清空筛选入口', async () => {
    fetchSearchMock.mockResolvedValue(response({ items: [], suggestion: null }))
    const page = await mountPage('/search?q=傅里叶变换')

    expect(page.text()).toContain('没有找到“傅里叶变换”的相关资料')
    expect(page.text()).toContain('数学一')
    expect(page.text()).toContain('清空筛选')
    expect(page.text()).toContain('问 AI')
  })

  it('搜索不可用时展示可重试的错误态', async () => {
    fetchSearchMock.mockRejectedValue(
      new ApiError({ message: '搜索暂时不可用，请稍后重试', code: 503, httpStatus: 503 }),
    )
    const page = await mountPage('/search?q=拉格朗日')

    expect(page.text()).toContain('搜索暂时不可用')
    expect(page.text()).toContain('重试')
  })

  it('无权限时展示无权限态并可跳转权限说明', async () => {
    fetchSearchMock.mockRejectedValue(
      new ApiError({ message: '没有权限', code: 403, httpStatus: 403 }),
    )
    const page = await mountPage('/search?q=拉格朗日')

    expect(page.text()).toContain('没有搜索权限')
    await findButton('查看权限说明').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/403')
  })

  it('题目结果只显示题干与开始练习，不出现答案与解析', async () => {
    fetchSearchMock.mockResolvedValue(response({ items: [question] }))
    const page = await mountPage('/search?q=拉格朗日')

    expect(page.text()).toContain('练习题')
    expect(page.text()).toContain('难度：中等')
    expect(page.text()).toContain('开始练习')
    expect(page.text()).not.toContain('答案')
    expect(page.text()).not.toContain('解析')  })
})

describe('分页', () => {
  it('下一页携带 nextCursor，上一页回到首屏游标', async () => {
    fetchSearchMock.mockResolvedValueOnce(
      response({ items: [lecture], nextCursor: 'cursor-page-2', hasMore: true }),
    )
    const page = await mountPage('/search?q=拉格朗日')

    await findButton('下一页').trigger('click')
    await flushPromises()
    expect(fetchSearchMock.mock.calls[1][0]).toMatchObject({ cursor: 'cursor-page-2' })
    expect(page.text()).toContain('第 2 页')

    await findButton('上一页').trigger('click')
    await flushPromises()
    expect(fetchSearchMock.mock.calls[2][0]).toMatchObject({ cursor: null })
    expect(page.text()).toContain('第 1 页')
  })
})

describe('联想与过期响应', () => {
  it('少于 2 个字符不请求联想，2 个字符起 300 ms 防抖', async () => {
    await mountPage('/search')
    vi.useFakeTimers()

    const input = wrapper!.find('input')
    await input.trigger('focus')

    await input.setValue('拉')
    await vi.advanceTimersByTimeAsync(500)
    expect(fetchSuggestionsMock).not.toHaveBeenCalled()

    await input.setValue('拉格')
    await vi.advanceTimersByTimeAsync(299)
    expect(fetchSuggestionsMock).not.toHaveBeenCalled()

    await vi.advanceTimersByTimeAsync(1)
    expect(fetchSuggestionsMock).toHaveBeenCalledTimes(1)
    expect(fetchSuggestionsMock.mock.calls[0][0]).toBe('拉格')
  })

  it('过期的联想响应不覆盖新请求', async () => {
    await mountPage('/search')
    vi.useFakeTimers()

    let resolveFirst: (value: { items: SuggestionItem[]; suggestion: null }) => void = () => {}
    let resolveSecond: (value: { items: SuggestionItem[]; suggestion: null }) => void = () => {}
    fetchSuggestionsMock
      .mockReturnValueOnce(
        new Promise((resolve) => {
          resolveFirst = resolve
        }),
      )
      .mockReturnValueOnce(
        new Promise((resolve) => {
          resolveSecond = resolve
        }),
      )

    const input = wrapper!.find('input')
    await input.trigger('focus')
    await input.setValue('拉格')
    await vi.advanceTimersByTimeAsync(300)
    await input.setValue('拉格朗')
    await vi.advanceTimersByTimeAsync(300)
    expect(fetchSuggestionsMock).toHaveBeenCalledTimes(2)

    resolveSecond({ items: [{ text: '拉格朗日中值定理', kind: 'KNOWLEDGE_POINT' }], suggestion: null })
    await tick()
    resolveFirst({ items: [{ text: '罗尔定理', kind: 'KNOWLEDGE_POINT' }], suggestion: null })
    await tick()

    expect(wrapper!.text()).toContain('拉格朗日中值定理')
    expect(wrapper!.text()).not.toContain('罗尔定理')
  })

  it('过期的搜索结果不覆盖新页面', async () => {
    let resolveSlow: (value: SearchResponse) => void = () => {}
    fetchSearchMock.mockReturnValueOnce(
      new Promise((resolve) => {
        resolveSlow = resolve
      }),
    )
    const page = await mountPage('/search?q=极限')

    let resolveFast: (value: SearchResponse) => void = () => {}
    fetchSearchMock.mockReturnValueOnce(
      new Promise((resolve) => {
        resolveFast = resolve
      }),
    )
    await router.push('/search?q=拉格朗日')
    await flushPromises()
    expect(fetchSearchMock).toHaveBeenCalledTimes(2)

    resolveFast(response({ items: [lecture] }))
    await flushPromises()
    resolveSlow(response({ items: [limitItem] }))
    await flushPromises()

    expect(page.text()).toContain('拉格朗日中值定理及应用')
    expect(page.text()).not.toContain('极限的计算')
  })
})

describe('筛选与操作', () => {
  it('窄屏筛选面板可展开，切换类型后写入 URL 并重查', async () => {
    const page = await mountPage('/search?q=拉格朗日')

    await page.find('.filters__toggle').trigger('click')
    expect(page.find('.filters__panel').classes()).toContain('filters__panel--open')

    await findButton('讲义').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.query.type).toBe('LECTURE')
    expect(fetchSearchMock.mock.calls[1][0]).toMatchObject({ type: 'LECTURE', cursor: null })
  })

  it('问 AI 携带当前关键词跳到 Chat', async () => {
    await mountPage('/search?q=拉格朗日')

    await findButton('问 AI').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.name).toBe('Chat')
    expect(router.currentRoute.value.query.q).toBe('拉格朗日')
  })

  it('搜索框支持键盘上下选择与回车确认联想项', async () => {
    const suggestion: SuggestionItem = { text: '拉格朗日中值定理', kind: 'KNOWLEDGE_POINT' }
    const box = mount(SearchBox, {
      props: { modelValue: '', suggestions: [suggestion] },
      global: { plugins: [ElementPlus] },
    })

    await box.find('input').trigger('focus')
    await box.trigger('keydown', { key: 'ArrowDown' })
    await box.trigger('keydown', { key: 'Enter' })

    expect(box.emitted('selectSuggestion')?.[0]?.[0]).toEqual(suggestion)
    box.unmount()
  })

  it('搜索框失焦后收起联想面板，Esc 也能收起', async () => {
    const box = mount(SearchBox, {
      props: { modelValue: '拉格朗日', suggestions: [{ text: '拉格朗日中值定理', kind: 'DOCUMENT' }] },
      global: { plugins: [ElementPlus] },
    })

    await box.trigger('keydown', { key: 'ArrowDown' })
    await flushPromises()
    expect(box.find('#search-suggestion-list').exists()).toBe(true)

    await box.find('input').trigger('blur')
    await new Promise((resolve) => setTimeout(resolve, 200))
    await flushPromises()
    expect(box.find('#search-suggestion-list').exists()).toBe(false)

    await box.trigger('keydown', { key: 'ArrowDown' })
    await flushPromises()
    expect(box.find('#search-suggestion-list').exists()).toBe(true)
    await box.trigger('keydown', { key: 'Escape' })
    expect(box.find('#search-suggestion-list').exists()).toBe(false)

    box.unmount()
  })
})

describe('老师验收项回归', () => {
  it('首页「数学一」科目入口真实生效：写入 subjectCode 并按科目浏览', async () => {
    fetchSearchMock.mockResolvedValue(response({ items: [lecture] }))
    const page = await mountPage('/search')

    const math1 = wrapper!.findAll('.landing__chip').find((node) => node.text().includes('数学一'))
    expect(math1).toBeTruthy()
    await math1!.trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.query.subjectCode).toBe('MATH1')
    expect(fetchSearchMock).toHaveBeenCalledWith(
      expect.objectContaining({ q: '', subjectCode: 'MATH1', cursor: null }),
      expect.anything(),
    )
    expect(page.text()).toContain('按科目浏览「数学一」')
  })

  it('零内容的科目不向学生展示，有内容后才出现', async () => {
    const page = await mountPage('/search')

    const cs408 = page.findAll('button').find((node) => node.text().includes('计算机 408'))
    expect(cs408).toBeUndefined()

    fetchSubjectsMock.mockResolvedValue({
      subjects: [
        { code: 'MATH1', name: '数学一', documentCount: 9 },
        { code: 'CS408', name: '计算机 408', documentCount: 4 },
      ],
    })
    page.unmount()
    wrapper = null
    const page2 = await mountPage('/search')
    const enabled = page2.findAll('button').find((node) => node.text().includes('计算机 408'))
    expect(enabled?.text()).toContain('4')
  })

  it('结果卡知识点可点，点击后按 knowledgePointId 重新筛选', async () => {
    await mountPage('/search?q=拉格朗日')

    const point = wrapper!.find('.result-card__point')
    expect(point.exists()).toBe(true)
    await point.trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.query.knowledgePointId).toBe('6001')
    expect(fetchSearchMock.mock.calls.at(-1)?.[0]).toMatchObject({ knowledgePointId: 6001 })
  })

  it('刷新带 cursor 的 URL 能回到同一页，翻页把游标写进 URL', async () => {
    fetchSearchMock.mockResolvedValueOnce(
      response({ items: [lecture], nextCursor: 'cursor-page-2', hasMore: true }),
    )
    const page = await mountPage('/search?q=拉格朗日')

    await findButton('下一页').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.query.cursor).toBe('cursor-page-2')
    expect(router.currentRoute.value.query.page).toBe('2')
    expect(page.text()).toContain('第 2 页')
  })

  it('联想项渲染服务端返回的前缀 <em>', async () => {
    await mountPage('/search')
    vi.useFakeTimers()
    fetchSuggestionsMock.mockResolvedValue({
      items: [
        {
          text: '二重积分的计算',
          kind: 'KNOWLEDGE_POINT',
          highlight: '<em>二重</em>积分的计算',
        },
      ],
    })

    const input = wrapper!.find('input')
    await input.trigger('focus')
    await input.setValue('二重')
    await vi.advanceTimersByTimeAsync(300)
    await tick()

    const highlighted = wrapper!.find('.suggestion-list__text em')
    expect(highlighted.exists()).toBe(true)
    expect(highlighted.text()).toBe('二重')
  })

  it('点非知识点联想会清空之前的知识点筛选，避免旧条件残留', async () => {
    await mountPage('/search?q=拉格朗日&knowledgePointId=6001')
    vi.useFakeTimers()
    fetchSuggestionsMock.mockResolvedValue({
      items: [
        {
          text: '拉格朗日余项',
          kind: 'DOCUMENT',
          highlight: '<em>拉格朗日余</em>项',
          docId: 12,
        },
      ],
    })

    const input = wrapper!.find('input')
    await input.trigger('focus')
    await input.setValue('拉格朗日余')
    await vi.advanceTimersByTimeAsync(300)
    await tick()
    const row = wrapper!.find('.suggestion-list__item')
    expect(row.exists()).toBe(true)
    await row.trigger('click')
    vi.useRealTimers()
    await flushPromises()

    expect(router.currentRoute.value.query.knowledgePointId).toBeUndefined()
    expect(fetchSearchMock.mock.calls.at(-1)?.[0]).toMatchObject({
      q: '拉格朗日余项',
      knowledgePointId: null,
    })
  })

  it('错字：联想像普通搜索建议，优先展示字面匹配并高亮用户输入，纠错词不高亮', async () => {
    await mountPage('/search')
    vi.useFakeTimers()
    fetchSuggestionsMock.mockResolvedValue({
      items: [
        {
          text: '中直定理公式',
          kind: 'DOCUMENT',
          highlight: '<em>中直定理</em>公式',
          docId: 12,
        },
        { text: '中值定理', kind: 'CORRECTION', highlight: '中值定理', subjectCode: null },
      ],
    })

    const input = wrapper!.find('input')
    await input.trigger('focus')
    await input.setValue('中直定理')
    await vi.advanceTimersByTimeAsync(300)
    await tick()

    const rows = wrapper!.findAll('.suggestion-list__item')
    expect(rows).toHaveLength(2)
    expect(rows[0].find('.suggestion-list__icon').exists()).toBe(true)
    expect(rows[0].find('em').text()).toBe('中直定理')
    expect(rows[1].find('em').exists()).toBe(false)
    expect(rows[1].text()).toContain('中值定理')
    expect(rows[1].find('.suggestion-list__kind').text()).toBe('纠错')
  })

  it('错字：输入框保留原词，结果直接按正确词召回且不额外显示纠错横幅', async () => {
    fetchSearchMock.mockResolvedValue(
      response({
        items: [
          {
            ...lecture,
            title: '拉格朗日中值定理及应用',
            titleHighlight: '拉格朗日<em>中值定理</em>及应用',
          },
          question,
        ],
        suggestion: '中值定理',
        effectiveQuery: '中值定理',
        autoCorrected: true,
      }),
    )
    const page = await mountPage('/search?q=中直定理')

    expect((page.find('input').element as HTMLInputElement).value).toBe('中直定理')
    expect(page.find('.search-page__spell').exists()).toBe(false)
    expect(page.find('.search-page__summary').text()).toContain('关键词「中直定理」')
    expect(page.find('.highlight-text em').text()).toBe('中值定理')
  })
})
