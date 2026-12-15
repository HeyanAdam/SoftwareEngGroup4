/**
 * 报告页类型。字段口径来自 V1.0 §6.1 / V1.1 §5（knowledge-state:view）。
 * 掌握度算法复用后端 KnowledgeStateService，前端不另算。
 */
import type { DeepLink } from '../../shared/deeplink'

/** GET /api/v1/knowledge-states → items（新契约 items+total，page 从 1） */
export interface KnowledgeStateItem {
  knowledgePointId: number
  name: string
  subject: string
  /** 0~1，两位小数 */
  masteryScore: number
  weaknessLabel: string
  wrongCount7d: number
  questionCount7d: number
  /** 带时区；无数据为 null */
  lastEventAt: string | null
  deepLink: DeepLink
}

/** 后端新分页统一口径（排错 §4.2） */
export interface Paged<T> {
  items: T[]
  total: number
}

/** page 从 1，size 默认 20 上限 100 */
export interface KnowledgeStateQuery {
  subject?: string
  weakOnly?: boolean
  page?: number
  size?: number
}
