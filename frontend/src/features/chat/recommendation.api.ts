/**
 * 实时推荐 API（成员 E）
 *
 * 统一走 shared/api/request.ts，前缀 /api/v1 已由 request 携带。
 * 组件不直接写 URL；所有错误交给调用方决定展示，不让推荐失败污染聊天。
 */

import { ApiError, createIdempotencyKey, get, post } from '../../shared/api/request'
import type {
  ChatAcceptResult,
  ChatDismissResult,
  ChatRecommendationList,
  PracticeQuestion,
  StartAttemptResult,
  SubmitAttemptResult,
} from './recommendation.types'

export const RECOMMENDATION_PATHS = {
  list: '/recommendations',
  accept: (id: number) => `/recommendations/${id}/accept`,
  dismiss: (id: number) => `/recommendations/${id}/dismiss`,
  practice: (questionId: number) => `/questions/${questionId}/practice`,
  attempts: '/question-attempts',
  submit: (attemptId: number) => `/question-attempts/${attemptId}/submit`,
} as const

/** GET /recommendations?scene=CHAT&contextType=MESSAGE&contextId=<assistantMessageId> */
export async function fetchChatRecommendations(
  assistantMessageId: number,
  limit = 5,
  refresh = false,
): Promise<ChatRecommendationList> {
  if (!assistantMessageId || assistantMessageId <= 0) {
    return { items: [], generatedAt: new Date().toISOString() }
  }
  return get<ChatRecommendationList>(RECOMMENDATION_PATHS.list, {
    params: {
      scene: 'CHAT',
      contextType: 'MESSAGE',
      contextId: assistantMessageId,
      limit,
      refresh,
    },
    // 首次/换一批由本地小模型实时出 3 道题，单批约 50~90 秒，不能沿用全局 15 秒超时
    timeout: 120000,
  })
}

/**
 * GET /recommendations?scene=REALTIME_PROFILE
 *
 * 实时画像推荐是用户级推荐池：查询只读取 Flink 已经写入的推荐，不会因为一次答疑而即时生成题目。
 */
export async function fetchRealtimeRecommendations(limit = 5): Promise<ChatRecommendationList> {
  return get<ChatRecommendationList>(RECOMMENDATION_PATHS.list, {
    params: {
      scene: 'REALTIME_PROFILE',
      limit,
    },
  })
}

export async function acceptChatRecommendation(
  id: number,
  targetDate: string,
  idempotencyKey: string,
): Promise<ChatAcceptResult> {
  if (!idempotencyKey) {
    throw new ApiError({ message: '缺少幂等键', code: 10000, httpStatus: 400 })
  }
  return post<ChatAcceptResult>(
    RECOMMENDATION_PATHS.accept(id),
    { targetDate },
    { headers: { 'Idempotency-Key': idempotencyKey } },
  )
}

export async function dismissChatRecommendation(id: number): Promise<ChatDismissResult> {
  return post<ChatDismissResult>(RECOMMENDATION_PATHS.dismiss(id), {})
}

/** 取题：后端不返回答案和解析（契约 §7.1） */
export async function fetchPracticeQuestion(questionId: number): Promise<PracticeQuestion> {
  return get<PracticeQuestion>(RECOMMENDATION_PATHS.practice(questionId))
}

/** 开始练习。同一 (userId, recommendationId) 重复调用返回原 attemptId。 */
export async function startQuestionAttempt(input: {
  questionId: number
  recommendationId?: number | null
  taskId?: number | null
}): Promise<StartAttemptResult> {
  return post<StartAttemptResult>(RECOMMENDATION_PATHS.attempts, {
    questionId: input.questionId,
    recommendationId: input.recommendationId ?? null,
    taskId: input.taskId ?? null,
  })
}

/** 提交答案。同一 attempt 只能提交一次。 */
export async function submitQuestionAttempt(
  attemptId: number,
  answer: string,
): Promise<SubmitAttemptResult> {
  if (!attemptId || attemptId <= 0) {
    throw new ApiError({ message: '缺少答题记录', code: 10000, httpStatus: 400 })
  }
  return post<SubmitAttemptResult>(RECOMMENDATION_PATHS.submit(attemptId), { answer })
}

export { createIdempotencyKey }

/** 是否为"推荐已失效/已过期"：页面据此展示过期卡而不是通用错误 */
export function isExpiredError(error: unknown): boolean {
  return error instanceof ApiError && (error.httpStatus === 409 || error.code === 409)
}

/** 是否为无权限：403 + 10008 / 10009 */
export function isForbiddenError(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    (error.httpStatus === 403 || error.code === 10008 || error.code === 10009)
  )
}
