/**
 * 错题本类型。字段口径来自 V1.0 §6.1 / 手册 §7.1。
 * 错题 = question_attempt 里 correct=0 的去重聚合，不新建错题表。
 */
import type { DeepLink, QuestionDifficulty } from '../today/types'

/** GET /api/v1/wrong-questions → items（新契约 items+total） */
export interface WrongQuestion {
  questionId: number
  /** ≤80 字 */
  stemPreview: string
  knowledgePointId: number | null
  difficulty: QuestionDifficulty
  /** 带时区 */
  lastWrongAt: string
  wrongCount: number
  deepLink: DeepLink
}

export interface WrongQuestionQuery {
  page?: number
  size?: number
  subject?: string
  knowledgePointId?: number
}

export interface Paged<T> {
  items: T[]
  total: number
}
