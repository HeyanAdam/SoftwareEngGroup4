/**
 * /search 的 URL 状态工具（契约 §5.1 + §5.5）
 *
 * 【精读】所属任务：全文检索（前端 URL 状态工具）。
 * 【精读】文件定位：parseSearchQuery 把 vue-router query 归一化为 SearchQuery（非法枚举回落默认值、参数截断）；buildSearchLocation 只把非默认值写回 URL；游标 base64 字符串原样透传不解析。
 * 【精读】最近搜索：存 localStorage 键 sa_search_recent，最多 8 条，与 URL 无关；清空只影响本地。
 * 【精读】易混：URL 是查询条件的唯一来源，刷新/前进后退/分享都靠这里恢复。
 *
 * - URL 是关键词、筛选、排序、分页位置的唯一来源，刷新与前进后退都必须能恢复；
 * - 只把「非默认值」写进 URL，保持链接干净；
 * - 游标是服务端下发的 search_after 值，原样放进 URL（不解析、不改写）；
 * - 最近搜索属于本地体验数据，与 URL 无关。
 */
import {
  DEFAULT_SEARCH_QUERY,
  SEARCH_DEFAULT_SIZE,
  SEARCH_KEYWORD_MAX,
  SEARCH_MAX_SIZE,
  SEARCH_SORT_LABELS,
  SEARCH_SUBJECT_LABELS,
  SEARCH_TYPE_LABELS,
  type SearchQuery,
  type SearchSort,
  type SearchSubjectCode,
  type SearchTypeFilter,
} from './search.types'

const RECENT_SEARCH_KEY = 'sa_search_recent'
const RECENT_SEARCH_MAX = 8

type RawQueryValue = string | string[] | null | undefined
export type RawQuery = Record<string, RawQueryValue>

function firstValue(value: RawQueryValue): string {
  if (Array.isArray(value)) return value[0] ?? ''
  return value ?? ''
}

function pickEnum<T extends string>(raw: string, allowed: readonly T[], fallback: T): T {
  const value = raw.trim()
  return (allowed as readonly string[]).includes(value) ? (value as T) : fallback
}

/** 把 vue-router 的 query 归一化成契约参数（非法值一律回落到默认值） */
export function parseSearchQuery(raw: RawQuery): SearchQuery {
  const keyword = firstValue(raw.q).trim().slice(0, SEARCH_KEYWORD_MAX)
  const knowledgePointRaw = firstValue(raw.knowledgePointId).trim()
  const knowledgePointId = Number.parseInt(knowledgePointRaw, 10)
  const sizeRaw = Number.parseInt(firstValue(raw.size).trim(), 10)
  const cursorRaw = firstValue(raw.cursor).trim()
  const pageRaw = Number.parseInt(firstValue(raw.page).trim(), 10)
  const autoCorrectRaw = firstValue(raw.autoCorrect).trim().toLowerCase()

  return {
    q: keyword,
    autoCorrect: !['false', '0', 'off'].includes(autoCorrectRaw),
    type: pickEnum<SearchTypeFilter>(
      firstValue(raw.type),
      ['ALL', 'LECTURE', 'KNOWLEDGE_CARD', 'QUESTION'],
      DEFAULT_SEARCH_QUERY.type,
    ),
    subjectCode: pickEnum<SearchSubjectCode>(
      firstValue(raw.subjectCode),
      ['ALL', 'MATH1', 'CS408'],
      DEFAULT_SEARCH_QUERY.subjectCode,
    ),
    knowledgePointId: Number.isFinite(knowledgePointId) && knowledgePointId > 0 ? knowledgePointId : null,
    sort: pickEnum<SearchSort>(
      firstValue(raw.sort),
      ['relevance', 'updatedAt', 'difficulty'],
      DEFAULT_SEARCH_QUERY.sort,
    ),
    cursor: cursorRaw ? cursorRaw : null,
    page: Number.isFinite(pageRaw) && pageRaw > 0 ? pageRaw : 1,
    size:
      Number.isFinite(sizeRaw) && sizeRaw > 0
        ? Math.min(sizeRaw, SEARCH_MAX_SIZE)
        : SEARCH_DEFAULT_SIZE,
  }
}

/** 生成写入 URL 的 query：默认值不写，首屏（无游标）不写 cursor/page */
export function buildSearchLocation(query: SearchQuery): Record<string, string> {
  const location: Record<string, string> = { q: query.q.trim() }
  if (query.autoCorrect === false) location.autoCorrect = 'false'
  if (query.type !== DEFAULT_SEARCH_QUERY.type) location.type = query.type
  if (query.subjectCode !== DEFAULT_SEARCH_QUERY.subjectCode) location.subjectCode = query.subjectCode
  if (query.knowledgePointId) location.knowledgePointId = String(query.knowledgePointId)
  if (query.sort !== DEFAULT_SEARCH_QUERY.sort) location.sort = query.sort
  if (query.size !== DEFAULT_SEARCH_QUERY.size) location.size = String(query.size)
  if (query.cursor) {
    location.cursor = query.cursor
    if ((query.page ?? 1) > 1) location.page = String(query.page)
  }
  return location
}

/** 当前是否处于「结果页」状态：有关键词，或按科目浏览（subjectCode 非 ALL） */
export function hasKeyword(query: Pick<SearchQuery, 'q'> & Partial<Pick<SearchQuery, 'subjectCode'>>): boolean {
  if (query.q.trim().length > 0) return true
  return Boolean(query.subjectCode && query.subjectCode !== 'ALL')
}

/** 把筛选参数拼成给用户看的摘要，用于结果区顶部与无障碍朗读 */
export function describeFilters(query: SearchQuery): string {
  const parts = [SEARCH_TYPE_LABELS[query.type], SEARCH_SUBJECT_LABELS[query.subjectCode]]
  if (query.sort !== 'relevance') parts.push(SEARCH_SORT_LABELS[query.sort])
  return parts.join(' · ')
}

/** 读取最近搜索（最多 8 条，去重、忽略非字符串） */
export function readRecentSearches(): string[] {
  try {
    const raw = localStorage.getItem(RECENT_SEARCH_KEY)
    const list: unknown = raw ? JSON.parse(raw) : []
    if (!Array.isArray(list)) return []
    return list
      .filter((item): item is string => typeof item === 'string' && item.trim().length > 0)
      .slice(0, RECENT_SEARCH_MAX)
  } catch {
    return []
  }
}

/** 记录一次搜索：新词置顶并截断到 8 条 */
export function pushRecentSearch(keyword: string): string[] {
  const word = keyword.trim()
  if (!word) return readRecentSearches()
  const next = [word, ...readRecentSearches().filter((item) => item !== word)].slice(
    0,
    RECENT_SEARCH_MAX,
  )
  try {
    localStorage.setItem(RECENT_SEARCH_KEY, JSON.stringify(next))
  } catch {
    /* 隐私模式下写入失败不影响搜索 */
  }
  return next
}

export function clearRecentSearches(): string[] {
  try {
    localStorage.removeItem(RECENT_SEARCH_KEY)
  } catch {
    /* 忽略 */
  }
  return []
}
