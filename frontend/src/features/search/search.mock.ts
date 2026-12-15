/**
 * 全文搜索前端 Mock（契约 §3 字段 + §5 行为）
 *
 * 用途：成员 A 的真实接口就绪前，页面按契约字段先跑通。
 * 开关：开发环境下默认关闭，localStorage 写 `sa_search_mock=on` 才启用 Mock；
 * 异常场景：localStorage 写 `sa_search_mock_scenario=empty|error|forbidden|index`。
 * Mock 只影响前端样例数据，不改变任何请求路径与字段名。
 */
import { ApiError } from '../../shared/api/request'
import {
  SEARCH_DEFAULT_SIZE,
  type SearchItem,
  type SearchSubjectOption,
  type SearchQuery,
  type SearchResponse,
  type SuggestionItem,
  type SearchSubjectsResponse,
  type SuggestionsResponse,
} from './search.types'

const MOCK_FLAG_KEY = 'sa_search_mock'
const MOCK_SCENARIO_KEY = 'sa_search_mock_scenario'
const MOCK_CURSOR_PREFIX = 'mock-cursor:'
const MOCK_DELAY = 240
const MOCK_SUGGEST_DELAY = 120

export type SearchMockScenario = 'normal' | 'empty' | 'error' | 'forbidden' | 'index'

/** 开发环境默认走真实接口，显式写 on 才启用 Mock */
export function isSearchMockEnabled(): boolean {
  if (!import.meta.env.DEV) return false
  try {
    return localStorage.getItem(MOCK_FLAG_KEY) === 'on'
  } catch {
    return false
  }
}

export function getSearchMockScenario(): SearchMockScenario {
  try {
    const value = localStorage.getItem(MOCK_SCENARIO_KEY)
    if (value === 'empty' || value === 'error' || value === 'forbidden' || value === 'index') {
      return value
    }
  } catch {
    /* 忽略 */
  }
  return 'normal'
}

export function resetSearchMock(): void {
  try {
    localStorage.removeItem(MOCK_SCENARIO_KEY)
    localStorage.removeItem(MOCK_FLAG_KEY)
  } catch {
    /* 忽略 */
  }
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, ms)
  })
}

/** 数学一验收样例：标题与摘要都带服务端风格的 <em> 高亮 */
const MOCK_ITEMS: SearchItem[] = [
  {
    id: 'material:12:3',
    resultType: 'LECTURE',
    title: '拉格朗日中值定理及应用',
    titleHighlight: '<em>拉格朗日</em>中值定理及应用',
    snippet:
      '若函数在闭区间连续、开区间可导，则存在一点使<em>拉格朗日</em>中值定理成立，可用来证明不等式与函数单调性。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: 12,
    chunkId: 3,
    pageNo: 12,
    knowledgePointNames: ['拉格朗日中值定理'],
    knowledgePointIds: [6001],
    score: 8.61,
    updatedAt: '2026-11-30T10:30:00+08:00',
  },
  {
    id: 'material:12:4',
    resultType: 'KNOWLEDGE_CARD',
    title: '拉格朗日中值定理适用条件速记',
    titleHighlight: '<em>拉格朗日</em>中值定理适用条件速记',
    snippet: '记忆三点：闭区间连续、开区间可导，罗尔定理另加端点函数值相等。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: 12,
    chunkId: 4,
    pageNo: 13,
    knowledgePointNames: ['拉格朗日中值定理', '罗尔定理'],
    knowledgePointIds: [6001, 6002],
    score: 7.42,
    updatedAt: '2026-11-30T10:32:00+08:00',
  },
  {
    id: 'question:101',
    resultType: 'QUESTION',
    title: '下列函数在给定区间上满足拉格朗日中值定理条件的是',
    titleHighlight: '下列函数在给定区间上满足<em>拉格朗日</em>中值定理条件的是',
    snippet: '考查定理的三个前提：闭区间连续、开区间可导，注意分段点处的可导性。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: null,
    chunkId: null,
    pageNo: null,
    knowledgePointNames: ['拉格朗日中值定理'],
    knowledgePointIds: [6001],
    score: 6.98,
    updatedAt: '2026-11-28T09:00:00+08:00',
    questionId: 101,
    difficulty: 'MEDIUM',
  },
  {
    id: 'material:8:2',
    resultType: 'LECTURE',
    title: '二重积分的计算与交换积分次序',
    titleHighlight: '二重积分的计算与交换积分次序',
    snippet: '直角坐标下先画区域再定限，必要时交换次序化难为易，极坐标适合圆域。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: 8,
    chunkId: 2,
    pageNo: 21,
    knowledgePointNames: ['二重积分的计算'],
    knowledgePointIds: [6101],
    score: 5.12,
    updatedAt: '2026-11-26T15:20:00+08:00',
  },
  {
    id: 'material:9:1',
    resultType: 'LECTURE',
    title: '全概率公式与贝叶斯公式',
    titleHighlight: '全概率公式与贝叶斯公式',
    snippet: '按完备事件组拆分样本空间，先算全概率再用贝叶斯反推后验概率。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: 9,
    chunkId: 1,
    pageNo: 5,
    knowledgePointNames: ['全概率公式与贝叶斯公式'],
    knowledgePointIds: [6201],
    score: 4.87,
    updatedAt: '2026-11-25T08:40:00+08:00',
  },
  {
    id: 'question:118',
    resultType: 'QUESTION',
    title: '用全概率公式计算产品次品率',
    titleHighlight: '用全概率公式计算产品次品率',
    snippet: '三家工厂供货比例不同，先按供货比例加权求次品率。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: null,
    chunkId: null,
    pageNo: null,
    knowledgePointNames: ['全概率公式与贝叶斯公式'],
    knowledgePointIds: [6201],
    score: 4.31,
    updatedAt: '2026-11-24T19:10:00+08:00',
    questionId: 118,
    difficulty: 'EASY',
  },
  {
    id: 'material:15:6',
    resultType: 'KNOWLEDGE_CARD',
    title: '线性方程组解的结构',
    titleHighlight: '线性方程组解的结构',
    snippet: '齐次方程组的基础解系维数为 n−r，非齐次通解等于特解加齐次通解。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: 15,
    chunkId: 6,
    pageNo: 33,
    knowledgePointNames: ['线性方程组解的结构'],
    knowledgePointIds: [6301],
    score: 3.95,
    updatedAt: '2026-11-22T11:05:00+08:00',
  },
  {
    id: 'material:16:7',
    resultType: 'LECTURE',
    title: '二次型与正定性判定',
    titleHighlight: '二次型与正定性判定',
    snippet: '顺序主子式全大于零即可判定正定，也可用特征值符号判断。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: 16,
    chunkId: 7,
    pageNo: 44,
    knowledgePointNames: ['二次型与正定性'],
    knowledgePointIds: [6402],
    score: 3.44,
    updatedAt: '2026-11-20T16:30:00+08:00',
  },
  {
    id: 'material:3:1',
    resultType: 'LECTURE',
    title: '极限的计算：等价无穷小替换',
    titleHighlight: '极限的计算：等价无穷小替换',
    snippet: '乘除结构可直接替换，加减结构需谨慎，必要时用泰勒展开。',
    subjectCode: 'MATH1',
    subjectName: '数学一',
    docId: 3,
    chunkId: 1,
    pageNo: 2,
    knowledgePointNames: ['极限的计算'],
    knowledgePointIds: [6501],
    score: 2.88,
    updatedAt: '2026-11-18T09:15:00+08:00',
  },
]

/** Mock 联想：知识点优先，其次资料标题 */
const MOCK_SUGGESTIONS: SuggestionItem[] = [
  {
    text: '拉格朗日中值定理',
    kind: 'KNOWLEDGE_POINT',
    knowledgePointId: 6001,
    subjectCode: 'MATH1',
  },
  { text: '拉格朗日中值定理及应用', kind: 'DOCUMENT', docId: 12, subjectCode: 'MATH1' },
  { text: '罗尔定理', kind: 'KNOWLEDGE_POINT', knowledgePointId: 6002, subjectCode: 'MATH1' },
  { text: '二重积分的计算', kind: 'KNOWLEDGE_POINT', knowledgePointId: 6101, subjectCode: 'MATH1' },
  {
    text: '全概率公式与贝叶斯公式',
    kind: 'KNOWLEDGE_POINT',
    knowledgePointId: 6201,
    subjectCode: 'MATH1',
  },
  {
    text: '线性方程组解的结构',
    kind: 'KNOWLEDGE_POINT',
    knowledgePointId: 6301,
    subjectCode: 'MATH1',
  },
  { text: '二次型与正定性判定', kind: 'DOCUMENT', docId: 16, subjectCode: 'MATH1' },
  { text: '极限的计算', kind: 'KNOWLEDGE_POINT', knowledgePointId: 6401, subjectCode: 'MATH1' },
]

/** 去掉 <em> 后再做关键词匹配，等价于「后端按原文命中」 */
function plainText(value: string): string {
  return value.replace(/<\/?em>/g, '')
}

function encodeCursor(offset: number): string {
  return `${MOCK_CURSOR_PREFIX}${offset}`
}

function decodeCursor(cursor: string | null): number {
  if (!cursor) return 0
  if (!cursor.startsWith(MOCK_CURSOR_PREFIX)) return -1
  const offset = Number.parseInt(cursor.slice(MOCK_CURSOR_PREFIX.length), 10)
  return Number.isFinite(offset) && offset >= 0 ? offset : -1
}

function throwScenario(): void {
  const scenario = getSearchMockScenario()
  if (scenario === 'error') {
    throw new ApiError({ message: '搜索暂时不可用，请稍后重试', code: 503, httpStatus: 503 })
  }
  if (scenario === 'index') {
    throw new ApiError({
      message: '搜索索引尚未初始化，管理员正在准备数据',
      code: 503,
      httpStatus: 503,
    })
  }
  if (scenario === 'forbidden') {
    throw new ApiError({ message: '当前账号没有搜索权限', code: 403, httpStatus: 403 })
  }
}

function sortItems(items: SearchItem[], sort: SearchQuery['sort']): SearchItem[] {
  const copy = [...items]
  if (sort === 'updatedAt') {
    copy.sort((a, b) => (b.updatedAt ?? '').localeCompare(a.updatedAt ?? ''))
  } else if (sort === 'difficulty') {
    const weight: Record<string, number> = { EASY: 1, MEDIUM: 2, HARD: 3 }
    copy.sort((a, b) => (weight[b.difficulty ?? ''] ?? 0) - (weight[a.difficulty ?? ''] ?? 0))
  } else {
    copy.sort((a, b) => b.score - a.score)
  }
  return copy
}

/** 模拟 GET /api/v1/search（字段与契约 §3.3 完全一致） */
export async function mockSearch(query: SearchQuery): Promise<SearchResponse> {
  await delay(MOCK_DELAY)
  throwScenario()

  const offset = decodeCursor(query.cursor)
  if (offset < 0) {
    throw new ApiError({ message: '游标已失效，请从第一页重新搜索', code: 400, httpStatus: 400 })
  }

  const original = query.q.trim()
  const correction =
    original && query.autoCorrect !== false ? mockCorrection(original.toLowerCase()) : null
  const effectiveQuery = correction ?? original
  const keyword = effectiveQuery.toLowerCase()
  const scenario = getSearchMockScenario()

  // 有关键词走关键词召回；没关键词但选了科目，等价于「按科目浏览」
  const browsing = !keyword && query.subjectCode !== 'ALL'
  let matched: SearchItem[] = []
  if (scenario !== 'empty' && (keyword || browsing)) {
    matched = MOCK_ITEMS.filter((item) => {
      if (query.type !== 'ALL' && item.resultType !== query.type) return false
      if (query.subjectCode !== 'ALL' && item.subjectCode !== query.subjectCode) return false
      if (!keyword) return true
      return (
        plainText(item.title).toLowerCase().includes(keyword) ||
        plainText(item.snippet).toLowerCase().includes(keyword)
      )
    })
  }

  // 自动纠错后按纠正词召回与高亮，效果与真实后端一致。
  if (correction) {
    matched = matched.map((item) => ({
      ...item,
      titleHighlight: emphasize(plainText(item.title), correction),
      snippet: emphasize(plainText(item.snippet), correction),
    }))
  }
  matched = sortItems(matched, query.sort)
  const size = Math.min(query.size || SEARCH_DEFAULT_SIZE, 50)
  const page = matched.slice(offset, offset + size)
  const nextOffset = offset + page.length
  const hasMore = nextOffset < matched.length

  return {
    items: page,
    nextCursor: hasMore ? encodeCursor(nextOffset) : null,
    hasMore,
    suggestion: correction,
    effectiveQuery,
    autoCorrected: Boolean(correction),
  }
}

/** 模拟服务端前缀高亮：只标第一次出现，等同于真实接口的 SuggestionItem.highlight */
function emphasize(text: string, keyword: string): string {
  if (!keyword) return text
  const index = text.toLowerCase().indexOf(keyword.toLowerCase())
  if (index < 0) return text
  return (
    text.slice(0, index) +
    '<em>' +
    text.slice(index, index + keyword.length) +
    '</em>' +
    text.slice(index + keyword.length)
  )
}

/** 模拟 GET /api/v1/search/subjects：数学一已收录，408 未导入 */
const MOCK_SUBJECTS: SearchSubjectOption[] = [
  { code: 'MATH1', name: '数学一', documentCount: MOCK_ITEMS.length },
  { code: 'CS408', name: '计算机 408', documentCount: 0 },
]

export async function mockSubjects(): Promise<SearchSubjectsResponse> {
  await delay(MOCK_SUGGEST_DELAY)
  throwScenario()
  return { subjects: MOCK_SUBJECTS }
}

/** 模拟 GET /api/v1/search/suggestions（契约 §3.2） */
export async function mockSuggestions(
  q: string,
  subjectCode: string,
): Promise<SuggestionsResponse> {
  await delay(MOCK_SUGGEST_DELAY)
  throwScenario()

  const keyword = q.trim().toLowerCase()
  if (keyword.length < 2) return { items: [] }

  const correction = mockCorrection(keyword)
  const items = MOCK_SUGGESTIONS.filter((item) => {
    if (subjectCode !== 'ALL' && item.subjectCode && item.subjectCode !== subjectCode) return false
    return item.text.toLowerCase().includes(keyword)
  })
    .slice(0, 8)
    .map((item) => ({ ...item, highlight: emphasize(item.text, q.trim()) }))

  if (correction) {
    // 像普通搜索建议一样追加；只有建议里真的包含用户输入时才高亮。
    items.push({
      kind: 'CORRECTION',
      text: correction,
      highlight: emphasize(correction, q.trim()),
      subjectCode: null,
    })
  }
  return { items }
}

/**
 * 模拟受控词表纠错：真实接口从 ES 聚合出知识点/标题后算编辑距离，
 * Mock 只保留老师验收用的两个错字样例。
 */
function mockCorrection(keyword: string): string | null {
  if (keyword === '中直定理') return '中值定理'
  if (keyword === '拉格朗日种值定理') {
    return '拉格朗日中值定理'
  }
  return null
}
