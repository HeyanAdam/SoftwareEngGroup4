import { get, post } from '../../../shared/api/request'
import type {
  PracticeBank,
  PracticeQuestion,
  StartPracticeResult,
  SubmitPracticeResult,
} from '../types'

export const PRACTICE_PATHS = {
  question: (questionId: number) => `/questions/${questionId}/practice`,
  banks: '/practice/banks',
  bank: (subject: string) => `/practice/banks/${encodeURIComponent(subject)}`,
  start: '/question-attempts',
  submit: (attemptId: number) => `/question-attempts/${attemptId}/submit`,
} as const

export function fetchPracticeBanks(): Promise<PracticeBank[]> {
  return get<PracticeBank[]>(PRACTICE_PATHS.banks)
}

export function fetchPracticeBank(subject: string): Promise<PracticeBank> {
  return get<PracticeBank>(PRACTICE_PATHS.bank(subject))
}

export function fetchPracticeQuestion(questionId: number): Promise<PracticeQuestion> {
  return get<PracticeQuestion>(PRACTICE_PATHS.question(questionId))
}

export function startPracticeAttempt(
  questionId: number,
  recommendationId?: number | null,
): Promise<StartPracticeResult> {
  return post<StartPracticeResult>(PRACTICE_PATHS.start, {
    questionId,
    recommendationId: recommendationId ?? null,
  })
}

export function submitPracticeAttempt(
  attemptId: number,
  answer: string,
): Promise<SubmitPracticeResult> {
  return post<SubmitPracticeResult>(PRACTICE_PATHS.submit(attemptId), { answer })
}
