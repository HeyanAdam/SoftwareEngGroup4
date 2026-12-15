/**
 * AI 答疑实时推荐类型（成员 E）
 *
 * 唯一口径：《实时推荐_00_共同契约与集成分支》第 8 / 10 / 11 章，
 * 以及后端 `RecommendationVO` / `StudyTaskVO` 的实际字段。
 * 聊天侧不复用旧的 TODAY 推荐结构：旧结构没有 contextId、question、reasonTags，
 * 无法做到"只更新当前这条助手消息"的上下文隔离。
 */

import type { StudyTask } from '../studyplan/types'

export type ChatRecommendationType = 'QUESTION' | 'KNOWLEDGE_POINT' | 'STUDY_TASK'
export type ChatRecommendationStatus = 'ACTIVE' | 'ACCEPTED' | 'DISMISSED' | 'EXPIRED'
export type ChatRecommendationAction = 'CREATE_TASK' | 'OPEN_KNOWLEDGE'

export interface RecommendationKnowledgePoint {
  id: number | null
  code: string | null
  name: string
}

export interface RecommendationQuestion {
  id: number
  stemPreview: string
  type: string
  difficulty: 'EASY' | 'MEDIUM' | 'HARD'
  estimatedMinutes: number
}

export interface ChatRecommendation {
  id: number
  scene: 'CHAT' | 'REALTIME_PROFILE'
  contextType: 'MESSAGE' | 'KNOWLEDGE_POINT'
  contextId: number
  type: ChatRecommendationType
  title: string
  reason: string
  reasonTags: string[]
  actionType: ChatRecommendationAction
  actionLabel: string
  actionPath: string | null
  score: number
  estimatedMinutes: number | null
  subject: string | null
  knowledgePoint: RecommendationKnowledgePoint | null
  question: RecommendationQuestion | null
  suggestedDueAt: string | null
  status: ChatRecommendationStatus
  acceptedTaskId: number | null
  createdAt: string
  expiresAt: string | null
}

export interface ChatRecommendationList {
  items: ChatRecommendation[]
  generatedAt: string
  realtimeStatus?: RealtimeRecommendationStatus
}

export type RealtimeRecommendationState =
  | 'READY'
  | 'NO_PROFILE'
  | 'STALE'
  | 'WAITING'
  | 'GENERATING'
  | 'NO_CANDIDATE'

export interface RealtimeRecommendationStatus {
  state: RealtimeRecommendationState
  knowledgePoint: RecommendationKnowledgePoint | null
  masteryScore: number | null
  confusionScore: number | null
  questionCount5m: number
  wrongCount30m: number
  correctRate7d: number | null
  lastActiveAt: string | null
  profileVersion: number | null
  profileFresh: boolean
  triggerReady: boolean
  triggerProgress: {
    questionCount5m: number
    questionCount5mTarget: number
    wrongCount30m: number
    wrongCount30mTarget: number
    confusionScore: number
    confusionScoreTarget: number
  }
}

export interface ChatAcceptResult {
  recommendation: ChatRecommendation
  task: StudyTask
}

export interface ChatDismissResult {
  recommendationId: number
  status: 'DISMISSED'
}

/** GET /questions/{id}/practice。后端不会返回答案和解析。 */
export interface PracticeQuestion {
  id: number
  questionCode: string
  type: string
  difficulty: string
  stem: string
  options: Record<string, string> | null
  knowledgePoints: Array<{ id: number; name: string }>
}

/** POST /question-attempts */
export interface StartAttemptResult {
  attemptId: number
  questionId: number
  status: string
  startedAt: string
}

export interface KnowledgePointStateResult {
  knowledgePointId: number
  masteryScore: number
  weaknessLabel: string | null
}

/** POST /question-attempts/{attemptId}/submit */
export interface SubmitAttemptResult {
  attemptId: number
  correct: boolean
  correctAnswer: string
  explanation: string
  knowledgePointState: KnowledgePointStateResult | null
}

export interface RecommendationUpdatedPayload {
  eventId: string
  scene: 'CHAT' | 'REALTIME_PROFILE'
  contextType: 'MESSAGE' | 'KNOWLEDGE_POINT'
  contextId: number
  knowledgePointId?: number
  reason?: string
  items: ChatRecommendation[]
  profile?: {
    masteryScore: number
    confusionScore: number
    questionCount5m: number
    wrongCount30m: number
    correctRate7d: number
    profileVersion: number
    lastActiveAt: string
  }
}

export interface StudyPlanUpdatedPayload {
  eventId: string
  taskId: number
  task: StudyTask
  reason: 'RECOMMENDATION_ACCEPTED' | string
}

export interface RecommendationUpdatedMessage {
  version?: 1
  type: 'recommendation.updated'
  requestId?: string
  serverTime?: string
  data: RecommendationUpdatedPayload
}

export interface StudyPlanUpdatedMessage {
  version?: 1
  type: 'study-plan.updated'
  requestId?: string
  serverTime?: string
  data: StudyPlanUpdatedPayload
}

/** 推荐卡状态机（指南第 5 章）。组件只读，不自行拼状态。 */
export type CoachItemPhase =
  | 'READY'
  | 'ACCEPTING'
  | 'ACCEPTED'
  | 'DISMISSING'
  | 'DISMISSED'
  | 'PRACTICING'
  | 'RESULT_CORRECT'
  | 'RESULT_WRONG'
  | 'ERROR'
  | 'EXPIRED'

export type CoachRailPhase =
  | 'IDLE'
  | 'WAITING'
  | 'LOADING'
  | 'READY'
  | 'EMPTY'
  | 'ERROR'
