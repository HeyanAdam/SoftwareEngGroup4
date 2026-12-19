/**
 * 模考类型。字段口径来自《契约_今日页与三条业务线_V1.1》模考章节与丙手册 §6~§8。
 * 后端分页统一 { items, total }，page 从 1 开始。
 */
import type { DeepLink } from '../../shared/deeplink'

export interface Paged<T> {
  items: T[]
  total: number
}

/** 试卷状态；对外只应看到 ANSWERING 与 SCORED */
export type PaperStatus = 'CREATED' | 'ANSWERING' | 'SUBMITTED' | 'SCORED'

/** 题型，与后端 question.type 一致 */
export type QuestionType =
  | 'SINGLE_CHOICE'
  | 'MULTIPLE_CHOICE'
  | 'TRUE_FALSE'
  | 'SHORT_ANSWER'
  | 'CALCULATION'
  | 'PROOF'

export interface KpBrief {
  knowledgePointId: number
  name: string | null
}

/** GET /mock-papers → items */
export interface PaperListItem {
  paperId: number
  title: string
  subject: string
  questionCount: number
  totalScore: number
  status: PaperStatus
  score: number | null
  correctCount: number | null
  startedAt: string | null
  submittedAt: string | null
  createTime: string | null
}

/** 卷内题目；未交卷时 answer / explanation / knowledgePoints 为 null */
export interface PaperQuestion {
  seq: number
  questionId: number
  type: QuestionType
  stem: string
  options: Record<string, string>
  score: number
  userAnswer: string | null
  correct: number | null
  answer: string | null
  explanation: string | null
  knowledgePoints: KpBrief[] | null
}

export interface WeakPoint {
  knowledgePointId: number
  name: string | null
  wrongCount: number
  totalCount: number
  deepLink: DeepLink | null
}

export interface MockReport {
  score: number | null
  totalScore: number
  correctCount: number | null
  questionCount: number
  weakKnowledgePoints: WeakPoint[]
}

/** GET /mock-papers/{paperId} */
export interface PaperDetail {
  paperId: number
  title: string
  subject: string
  questionCount: number
  totalScore: number
  status: PaperStatus
  score: number | null
  correctCount: number | null
  startedAt: string | null
  submittedAt: string | null
  questions: PaperQuestion[]
  report: MockReport | null
}

export interface CreatePaperPayload {
  subject: string
  knowledgePointId?: number
  questionCount: number
}

export interface SubmitAnswer {
  questionId: number
  answer: string
}

export interface SubmitResult {
  paperId: number
  status: PaperStatus
  score: number | null
  totalScore: number
  correctCount: number | null
  questionCount: number
}

/** 后端题库接口异常时的保底学科；正常页面会使用两个题库的实时可用题量。 */
export const MOCK_SUBJECTS = ['数学一', 'CS408'] as const

/** 题量档位，与后端校验区间 5~10 一致 */
export const QUESTION_COUNT_OPTIONS = [5, 6, 7, 8, 9, 10] as const
