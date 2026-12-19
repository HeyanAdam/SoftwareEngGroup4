/**
 * 全文搜索接口层（合作契约 §3）
 *
 * 【精读】所属任务：全文检索（前端接口层）。
 * 【精读】文件定位：封装 GET /api/v1/search、/search/suggestions、/search/subjects 三个接口；buildSearchParams 只在有值时下发 knowledgePointId/cursor，autoCorrect=false 才显式传。
 * 【精读】错误分类 toSearchFailure：403→forbidden；400 含“游标”→cursor（页面会清游标重查）；503 含“索引”→indexNotReady（说明别名未初始化）；503→unavailable；status 0→network；页面据此展示不同文案与是否可重试。
 * 【精读】边界：前端只传参数、只做分类展示，不在本地过滤/改写服务端结果。
 *
 * - 前缀 /api/v1 由 shared/api/request 统一携带；
 * - 请求参数名严格按契约：q / type / subjectCode / knowledgePointId / sort / cursor / size；
 * - 前端只负责传参数，绝不在本地重新过滤服务端结果。
 */
import { ApiError, get } from '../../shared/api/request'
import type {
  SearchFailure,
  SearchQuery,
  SearchResponse,
  SearchSubjectsResponse,
  SuggestionsResponse,
} from './search.types'

export const SEARCH_PATHS = {
  search: '/search',
  suggestions: '/search/suggestions',
  subjects: '/search/subjects',
} as const

/** 组装 GET /api/v1/search 的查询参数：空值不下发 */
export function buildSearchParams(query: SearchQuery): Record<string, string | number> {
  const params: Record<string, string | number> = {
    q: query.q.trim(),
    type: query.type,
    subjectCode: query.subjectCode,
    sort: query.sort,
    size: query.size,
  }
  if (query.knowledgePointId) params.knowledgePointId = query.knowledgePointId
  if (query.cursor) params.cursor = query.cursor
  if (query.autoCorrect === false) params.autoCorrect = 'false'
  return params
}

export interface RequestOptions {
  signal?: AbortSignal
}

/** GET /api/v1/search：首屏不传 cursor，翻页传上一页的 nextCursor */
export async function fetchSearch(
  query: SearchQuery,
  options: RequestOptions = {},
): Promise<SearchResponse> {
  return get<SearchResponse>(SEARCH_PATHS.search, {
    params: buildSearchParams(query),
    ...(options.signal ? { signal: options.signal } : {}),
  })
}

/** GET /api/v1/search/suggestions */
export async function fetchSuggestions(
  q: string,
  subjectCode: SearchQuery['subjectCode'],
  options: RequestOptions = {},
): Promise<SuggestionsResponse> {
  return get<SuggestionsResponse>(SEARCH_PATHS.suggestions, {
    params: { q: q.trim(), subjectCode },
    ...(options.signal ? { signal: options.signal } : {}),
  })
}

/** GET /api/v1/search/subjects：知识库实际收录了哪些科目，由后端说了算 */
export async function fetchSubjects(
  options: RequestOptions = {},
): Promise<SearchSubjectsResponse> {
  return get<SearchSubjectsResponse>(SEARCH_PATHS.subjects, {
    ...(options.signal ? { signal: options.signal } : {}),
  })
}

/**
 * 把后端错误归一化成页面状态（契约 §3.4）。
 * 前端不改后端错误结构，只做分类展示。
 */
export function toSearchFailure(error: unknown): SearchFailure {
  if (error instanceof ApiError) {
    const status = error.httpStatus
    if (status === 403 || error.code === 403) {
      return { kind: 'forbidden', message: '当前账号没有搜索权限', retryable: false }
    }
    if (status === 400 || error.code === 400) {
      if (error.message.includes('游标')) {
        return { kind: 'cursor', message: error.message, retryable: false }
      }
      return {
        kind: 'param',
        message: '搜索参数不合法，请修改关键词或筛选条件后再试',
        retryable: false,
      }
    }
    if (status === 503 || error.code === 503) {
      if (error.message.includes('索引')) {
        return {
          kind: 'indexNotReady',
          message: '搜索索引正在准备中，管理员稍后即可开放搜索',
          retryable: true,
        }
      }
      return { kind: 'unavailable', message: '搜索暂时不可用，请稍后重试', retryable: true }
    }
    if (status === 0) {
      return { kind: 'network', message: '网络异常，请检查网络后重试', retryable: true }
    }
    return { kind: 'unknown', message: error.message || '搜索失败，请稍后重试', retryable: true }
  }
  return { kind: 'unknown', message: '搜索失败，请稍后重试', retryable: true }
}
