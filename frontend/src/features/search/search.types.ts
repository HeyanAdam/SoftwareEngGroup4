/**
 * 全文搜索前端类型（合作契约 §3，字段名以契约为唯一来源，不得私自改名）
 *
 * 【精读】所属任务：全文检索（前端类型与常量表）。
 * 【精读】重点类型：SearchQuery 是写入 URL 的完整查询条件；SearchItem 是单条结果；SearchFailure 的 kind（forbidden/cursor/param/indexNotReady/unavailable/network/unknown）决定页面展示哪种错误态。
 * 【精读】常量：SEARCH_DEFAULT_SIZE/MAX_SIZE 与后端 20/50 对齐；联想防抖 300ms、最小 2 字符；HOT_SEARCH_KEYWORDS 只是落地页静态引导词。
 *
 * 请求参数：q / type / subjectCode / knowledgePointId / sort / cursor / size
 * 响应字段：items / nextCursor / hasMore / suggestion / titleHighlight / snippet
 */

/** 结果类型筛选：全部 / 讲义 / 知识卡 / 练习题 */
export type SearchTypeFilter = 'ALL' | 'LECTURE' | 'KNOWLEDGE_CARD' | 'QUESTION'

/** 单条结果的真实类型：不含 ALL */
export type SearchResultType = Exclude<SearchTypeFilter, 'ALL'>

/** 科目：当前只验收数学一，408 作为同一契约的后续扩展 */
export type SearchSubjectCode = 'ALL' | 'MATH1' | 'CS408'

/** 排序：相关度 / 最新更新 / 题目难度 */
export type SearchSort = 'relevance' | 'updatedAt' | 'difficulty'

/** 联想条目类型：后端 SuggestionService 实际只会产出这三种 */
export type SuggestionKind = 'KNOWLEDGE_POINT' | 'DOCUMENT' | 'CORRECTION'

/** 题目难度：仅题目结果返回，且不返回答案与解析 */
export type QuestionDifficulty = 'EASY' | 'MEDIUM' | 'HARD'

/** 搜索结果条目（契约 §3.3） */
export interface SearchItem {
  id: string
  resultType: SearchResultType
  title: string
  /** 服务端高亮标题，只允许 <em> 标签 */
  titleHighlight: string
  /** 服务端高亮摘要，只允许 <em> 标签 */
  snippet: string
  subjectCode: SearchSubjectCode
  subjectName: string
  docId: number | null
  chunkId: number | null
  pageNo: number | null
  knowledgePointNames: string[]
  /** 知识点 id，与 knowledgePointNames 一一对应，用于点击设筛选 */
  knowledgePointIds?: number[]
  /** 服务端高亮的知识点名，只允许 <em> 标签 */
  knowledgePointHighlights?: string[]
  score: number
  updatedAt: string | null
  /** 仅题目结果携带 */
  questionId?: number | null
  /** 仅题目结果携带 */
  difficulty?: QuestionDifficulty | null
}

/** 搜索响应（契约 §3.3） */
export interface SearchResponse {
  items: SearchItem[]
  nextCursor: string | null
  hasMore: boolean
  /**
   * 「您是不是要找」：后端用受控词表做字符级纠错，**有结果时也会返回**
   * （关键词写错时 IK 会按单字拆开凑出一堆弱相关结果，不能只看有没有结果）。
   */
  suggestion: string | null
  /** 本次实际用于召回与高亮的查询词；自动纠错时等于 suggestion */
  effectiveQuery?: string
  /** 后端是否已自动使用纠正词完成召回 */
  autoCorrected?: boolean
}

/** 联想条目（契约 §3.2） */
export interface SuggestionItem {
  text: string
  kind: SuggestionKind
  /** 服务端补好 <em> 前缀的展示文本，缺失时回落到 text */
  highlight?: string | null
  knowledgePointId?: number | null
  docId?: number | null
  subjectCode?: SearchSubjectCode | null
}

/** 联想响应（契约 §3.2） */
/** 联想响应：纠错项由后端排在 items 第一位（kind=CORRECTION），前端不再自己拼 */
export interface SuggestionsResponse {
  items: SuggestionItem[]
}

/** 已收录科目（GET /api/v1/search/subjects）：前端不再写死 408 是否可用 */
export interface SearchSubjectOption {
  code: SearchSubjectCode
  name: string
  documentCount: number
}

export interface SearchSubjectsResponse {
  subjects: SearchSubjectOption[]
}

/** 归一化后的搜索请求参数 */
export interface SearchQuery {
  q: string
  /** 默认 true；调用方明确要求按原词搜索、关闭自动纠错时为 false */
  autoCorrect?: boolean
  type: SearchTypeFilter
  subjectCode: SearchSubjectCode
  knowledgePointId: number | null
  sort: SearchSort
  /** 首屏为空 */
  cursor: string | null
  /** 页码：只用于展示与 URL 恢复，服务端翻页仍靠游标 */
  page?: number
  size: number
}

/** 筛选栏使用的参数子集（不含关键词、游标与页大小） */
export type SearchFilterValue = Pick<
  SearchQuery,
  'type' | 'subjectCode' | 'sort' | 'knowledgePointId'
>

/** 前端错误分类：决定展示哪种状态（契约 §3.4） */
export type SearchFailureKind =
  | 'param'
  | 'forbidden'
  | 'unavailable'
  | 'indexNotReady'
  | 'cursor'
  | 'network'
  | 'unknown'

export interface SearchFailure {
  kind: SearchFailureKind
  message: string
  retryable: boolean
}

export const SEARCH_TYPE_LABELS: Record<SearchTypeFilter, string> = {
  ALL: '全部资料',
  LECTURE: '讲义',
  KNOWLEDGE_CARD: '知识卡',
  QUESTION: '练习题',
}

export const SEARCH_SUBJECT_LABELS: Record<SearchSubjectCode, string> = {
  ALL: '全部科目',
  MATH1: '数学一',
  CS408: '计算机 408',
}

export const SEARCH_SORT_LABELS: Record<SearchSort, string> = {
  relevance: '相关度',
  updatedAt: '最新更新',
  difficulty: '题目难度',
}

export const SEARCH_DIFFICULTY_LABELS: Record<QuestionDifficulty, string> = {
  EASY: '简单',
  MEDIUM: '中等',
  HARD: '困难',
}

/** 契约 §3.1：size 默认 20，最大 50 */
export const SEARCH_DEFAULT_SIZE = 20
export const SEARCH_MAX_SIZE = 50
/** 契约 §3.1：q 长度 1 至 100 */
export const SEARCH_KEYWORD_MAX = 100
/** 契约 §5.2：少于 2 个字符不请求联想 */
export const SEARCH_SUGGESTION_MIN_LENGTH = 2
/** 契约 §5.2：联想 300 ms 防抖 */
export const SEARCH_SUGGESTION_DEBOUNCE = 300

export const DEFAULT_SEARCH_QUERY: SearchQuery = {
  q: '',
  autoCorrect: true,
  type: 'ALL',
  subjectCode: 'ALL',
  knowledgePointId: null,
  sort: 'relevance',
  cursor: null,
  page: 1,
  size: SEARCH_DEFAULT_SIZE,
}

/**
 * 首页热门搜索词：前端内置的静态引导词（后端没有热词接口，search_history 只写不读）。
 * 不得写死「数学一」作为唯一科目，408 复用同一列表扩展。
 */
export const HOT_SEARCH_KEYWORDS = [
  '拉格朗日中值定理',
  '二重积分',
  '全概率公式',
  '线性方程组',
  '二次型',
]
