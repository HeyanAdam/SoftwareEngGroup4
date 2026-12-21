/**
 * 错题本接口适配层（V1.0 §6.1 / 手册 §7）：
 * - GET /wrong-questions：新口径 items+total，page 从 1、size 默认 20 上限 100；
 * - POST /wrong-questions/{id}/mastered：标记已掌握，请求体不传 userId。
 * 只声明调用，不写 Mock/fixture；统一走 shared/api/request.ts。
 */
import { get, post } from '../../../shared/api/request'
import type { ChatRecommendationList } from '../../chat/recommendation.types'
import type { Paged, WrongQuestion, WrongQuestionQuery } from '../types'

export const WRONG_QUESTION_PATHS = {
  list: '/wrong-questions',
  mastered: (questionId: number) => `/wrong-questions/${questionId}/mastered`,
  recommendations: (questionId: number) => `/wrong-questions/${questionId}/recommendations`,
} as const

export function getWrongQuestions(query: WrongQuestionQuery = {}): Promise<Paged<WrongQuestion>> {
  const { page = 1, size = 20, subject, knowledgePointId } = query
  return get<Paged<WrongQuestion>>(WRONG_QUESTION_PATHS.list, {
    params: {
      page,
      size: Math.min(size, 100),
      ...(subject ? { subject } : {}),
      ...(knowledgePointId != null ? { knowledgePointId } : {}),
    },
  })
}

/** 标记已掌握：用户身份由服务端从 Sa-Token 取，前端不传 userId */
export function markQuestionMastered(questionId: number): Promise<void> {
  return post<void>(WRONG_QUESTION_PATHS.mastered(questionId), {})
}

/** 针对一道待复习错题，直接从已发布题库获取同知识点备选题。 */
export function getWrongQuestionRecommendations(
  questionId: number,
): Promise<ChatRecommendationList> {
  return post<ChatRecommendationList>(
    WRONG_QUESTION_PATHS.recommendations(questionId),
    {},
  )
}
