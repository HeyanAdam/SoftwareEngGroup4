/**
 * 报告页 - 知识点掌握度接口适配层。
 * GET /api/v1/knowledge-states（V1.0 §6.1）：只声明调用，不写 Mock/fixture。
 * 新口径 items+total、page 从 1；统一走 shared/api/request.ts。
 */
import { get } from '../../../shared/api/request'
import type { KnowledgeStateQuery, KnowledgeStateItem, Paged } from '../types'

export const REPORT_PATHS = {
  knowledgeStates: '/knowledge-states',
} as const

/** page 从 1，size 默认 20 上限 100 */
export function fetchKnowledgeStates(query: KnowledgeStateQuery = {}): Promise<Paged<KnowledgeStateItem>> {
  const { page = 1, size = 20, subject, weakOnly } = query
  return get<Paged<KnowledgeStateItem>>(REPORT_PATHS.knowledgeStates, {
    params: {
      page,
      size: Math.min(size, 100),
      ...(subject ? { subject } : {}),
      ...(weakOnly ? { weakOnly: true } : {}),
    },
  })
}
