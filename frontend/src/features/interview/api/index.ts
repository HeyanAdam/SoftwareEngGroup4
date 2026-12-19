/**
 * 复试训练接口层（契约冻结：/api/v1/interview/*）
 *
 * 跟随 imageQuestion.api.ts 的写法：只做「请求 → 类型化数据」，
 * 统一走 shared/api/request.ts（baseURL 已含 /api/v1，R<T> 自动解包，业务失败抛 ApiError）。
 * 契约红线：本 feature 不建任何 mock，全部真实接口。
 */

import { createIdempotencyKey, get, post } from '../../../shared/api/request'
import type {
  AnalyzeInterviewResult,
  CreateInterviewSessionResult,
  InterviewQuestion,
  InterviewQuestionQuery,
  InterviewSessionDetail,
  InterviewSessionPage,
  UploadInterviewMediaResult,
} from '../types'

export const INTERVIEW_PATHS = {
  questions: '/interview/questions',
  sessions: '/interview/sessions',
  session: (sessionId: number): string => `/interview/sessions/${sessionId}`,
  media: (sessionId: number): string => `/interview/sessions/${sessionId}/media`,
  analyze: (sessionId: number): string => `/interview/sessions/${sessionId}/analyze`,
} as const

/** 题目列表 GET /interview/questions?subject=&category=（空筛选不传参） */
export function fetchInterviewQuestions(
  query: InterviewQuestionQuery = {},
): Promise<InterviewQuestion[]> {
  return get<InterviewQuestion[]>(INTERVIEW_PATHS.questions, {
    params: {
      subject: query.subject || undefined,
      category: query.category || undefined,
    },
  })
}

/** 创建会话 POST /interview/sessions {questionId} */
export function createInterviewSession(
  questionId: number,
  idempotencyKey: string = createIdempotencyKey(),
): Promise<CreateInterviewSessionResult> {
  return post<CreateInterviewSessionResult>(
    INTERVIEW_PATHS.sessions,
    { questionId },
    { headers: { 'Idempotency-Key': idempotencyKey } },
  )
}

/** 绑定录制文件 POST /interview/sessions/{id}/media {fileId, durationSeconds} */
export function uploadInterviewMedia(
  sessionId: number,
  fileId: number,
  durationSeconds: number,
): Promise<UploadInterviewMediaResult> {
  return post<UploadInterviewMediaResult>(INTERVIEW_PATHS.media(sessionId), {
    fileId,
    durationSeconds,
  })
}

/** 触发分析 POST /interview/sessions/{id}/analyze */
export function analyzeInterviewSession(
  sessionId: number,
  idempotencyKey: string = createIdempotencyKey(),
): Promise<AnalyzeInterviewResult> {
  return post<AnalyzeInterviewResult>(
    INTERVIEW_PATHS.analyze(sessionId),
    undefined,
    { headers: { 'Idempotency-Key': idempotencyKey } },
  )
}

/** 会话详情 GET /interview/sessions/{id}（含 FINISHED 时的 report） */
export function fetchInterviewSession(sessionId: number): Promise<InterviewSessionDetail> {
  return get<InterviewSessionDetail>(INTERVIEW_PATHS.session(sessionId))
}

/** 历史会话分页 GET /interview/sessions?page=&size=（page 从 1，items + total） */
export function fetchInterviewSessionPage(page = 1, size = 10): Promise<InterviewSessionPage> {
  return get<InterviewSessionPage>(INTERVIEW_PATHS.sessions, { params: { page, size } })
}
