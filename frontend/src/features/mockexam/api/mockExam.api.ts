import { get, post } from '../../../shared/api/request'
import type { MockPaperDetail, MockPaperPage, MockPaperReport } from '../types'

export const MOCK_EXAM_PATHS = {
  list: '/mock-papers',
  create: '/mock-papers',
  detail: (paperId: number) => `/mock-papers/${paperId}`,
  submit: (paperId: number) => `/mock-papers/${paperId}/submit`,
  report: (paperId: number) => `/mock-papers/${paperId}/report`,
} as const

export function fetchMockPapers(page = 1, size = 20): Promise<MockPaperPage> {
  return get<MockPaperPage>(MOCK_EXAM_PATHS.list, { params: { page, size } })
}

export function createMockPaper(payload: {
  subject: string
  knowledgePointId?: number | null
  questionCount: number
}): Promise<MockPaperDetail> {
  return post<MockPaperDetail>(MOCK_EXAM_PATHS.create, payload)
}

export function fetchMockPaper(paperId: number): Promise<MockPaperDetail> {
  return get<MockPaperDetail>(MOCK_EXAM_PATHS.detail(paperId))
}

export function submitMockPaper(
  paperId: number,
  answers: Array<{ questionId: number; answer: string }>,
): Promise<MockPaperReport> {
  return post<MockPaperReport>(MOCK_EXAM_PATHS.submit(paperId), { answers })
}

export function fetchMockPaperReport(paperId: number): Promise<MockPaperReport> {
  return get<MockPaperReport>(MOCK_EXAM_PATHS.report(paperId))
}
