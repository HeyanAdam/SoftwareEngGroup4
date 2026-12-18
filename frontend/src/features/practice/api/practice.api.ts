import { get, post } from '../../../shared/api/request'
import type {
  PracticeCatalogPage,
  PracticeQuestion,
  StartPracticeResult,
  SubmitPracticeResult,
} from '../types'

export const PRACTICE_PATHS = {
  catalog: '/questions',
  question: (questionId: number) => `/questions/${questionId}/practice`,
  start: '/question-attempts',
  submit: (attemptId: number) => `/question-attempts/${attemptId}/submit`,
} as const

export function fetchPracticeCatalog(
  subject = '',
  page = 1,
  size = 50,
): Promise<PracticeCatalogPage> {
  return get<PracticeCatalogPage>(PRACTICE_PATHS.catalog, {
    params: {
      page,
      size,
      ...(subject ? { subject } : {}),
    },
  })
}

export function fetchPracticeQuestion(questionId: number): Promise<PracticeQuestion> {
  return get<PracticeQuestion>(PRACTICE_PATHS.question(questionId))
}

export function startPracticeAttempt(questionId: number): Promise<StartPracticeResult> {
  return post<StartPracticeResult>(PRACTICE_PATHS.start, { questionId })
}

export function submitPracticeAttempt(
  attemptId: number,
  answer: string,
): Promise<SubmitPracticeResult> {
  return post<SubmitPracticeResult>(PRACTICE_PATHS.submit(attemptId), { answer })
}
