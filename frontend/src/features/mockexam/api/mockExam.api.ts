/**
 * 模考接口适配层（丙手册 §6~§8）：
 * - POST /mock-papers：组卷，返回不含答案的试卷详情；
 * - POST /mock-papers/{paperId}/submit：同步交卷判分；
 * - GET  /mock-papers/{paperId}：详情，已交卷时同时带报告；
 * - GET  /mock-papers：列表，新口径 items+total，page 从 1、size 默认 20 上限 100。
 * 只声明调用，统一走 shared/api/request.ts，不新建 axios 实例。
 */
import { get, post } from '../../../shared/api/request'
import type {
  CreatePaperPayload,
  Paged,
  PaperDetail,
  PaperListItem,
  SubmitAnswer,
  SubmitResult,
} from '../types'

export const MOCK_EXAM_PATHS = {
  list: '/mock-papers',
  detail: (paperId: number) => `/mock-papers/${paperId}`,
  submit: (paperId: number) => `/mock-papers/${paperId}/submit`,
} as const

export function listMockPapers(page = 1, size = 20): Promise<Paged<PaperListItem>> {
  return get<Paged<PaperListItem>>(MOCK_EXAM_PATHS.list, {
    params: { page, size: Math.min(size, 100) },
  })
}

export function getMockPaper(paperId: number): Promise<PaperDetail> {
  return get<PaperDetail>(MOCK_EXAM_PATHS.detail(paperId))
}

export function createMockPaper(payload: CreatePaperPayload): Promise<PaperDetail> {
  return post<PaperDetail>(MOCK_EXAM_PATHS.list, payload)
}

/** 交卷：answers 允许缺项，缺项按未作答判错；后端保证幂等，不写第二组答题记录 */
export function submitMockPaper(paperId: number, answers: SubmitAnswer[]): Promise<SubmitResult> {
  return post<SubmitResult>(MOCK_EXAM_PATHS.submit(paperId), { answers })
}