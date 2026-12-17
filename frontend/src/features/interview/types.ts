/**
 * 复试训练（interview）类型定义
 *
 * 契约（冻结）：/api/v1/interview/*，响应统一 R<T> {code,message,data}，走 shared/api/request 解包。
 * - 时间字段为带 +08:00 的 ISO 字符串；
 * - 分页结构 items + total，page 从 1 开始；
 * - 题目列表不含 referencePoints。
 */

/** 复试题目（GET /interview/questions 列表项） */
export interface InterviewQuestion {
  id: number
  subject: string
  category: string
  content: string
  /** 难度：契约未固化取值类型，前端按 number / string 双兼容展示 */
  difficulty: string | number
  /** 准备时长（秒），录制前的倒计时 */
  prepareSeconds: number
  /** 回答时长（秒），录制倒计时上限 */
  answerSeconds: number
}

/** 题目筛选参数（GET /interview/questions?subject=&category=） */
export interface InterviewQuestionQuery {
  subject?: string
  category?: string
}

/** 会话状态机（后端为准）：CREATED → UPLOADED → ANALYZING → FINISHED / FAILED */
export type InterviewSessionStatus = 'CREATED' | 'UPLOADED' | 'ANALYZING' | 'FINISHED' | 'FAILED'

/** 会话状态中文文案（列表 tag、会话页头部共用） */
export const INTERVIEW_STATUS_TEXT: Record<InterviewSessionStatus, string> = {
  CREATED: '待录制',
  UPLOADED: '已上传',
  ANALYZING: '分析中',
  FINISHED: '已完成',
  FAILED: '失败',
}

/** 会话状态 → AppStatusTag 语义类型 */
export const INTERVIEW_STATUS_TAG: Record<
  InterviewSessionStatus,
  'info' | 'primary' | 'warning' | 'success' | 'danger'
> = {
  CREATED: 'info',
  UPLOADED: 'primary',
  ANALYZING: 'warning',
  FINISHED: 'success',
  FAILED: 'danger',
}

/** 会话里的题目摘要（POST sessions 返回 / GET session 详情共用） */
export interface InterviewSessionQuestion {
  id: number
  content: string
  category: string
  prepareSeconds: number
  answerSeconds: number
}

/** POST /interview/sessions {questionId} 响应 */
export interface CreateInterviewSessionResult {
  sessionId: number
  question: InterviewSessionQuestion
}

/** POST /interview/sessions/{id}/media {fileId, durationSeconds} 响应 */
export interface UploadInterviewMediaResult {
  sessionId: number
  status: 'UPLOADED'
}

/** POST /interview/sessions/{id}/analyze 响应 */
export interface AnalyzeInterviewResult {
  sessionId: number
  status: 'ANALYZING'
}

/** 报告四维分：逻辑 / 完整性 / 表达 / 专业性 */
export interface InterviewDimensions {
  logic: number
  completeness: number
  expression: number
  professional: number
}

/** 逐句反馈：时间区间（毫秒）+ 原文 + 问题 + 等级（等级枚举契约未固化，按字符串着色） */
export interface InterviewSentenceFeedback {
  startMs: number
  endMs: number
  text: string
  issue: string
  level: string
}

/** 客观指标：语速 / 口头禅次数 / 长停顿次数 */
export interface InterviewMetrics {
  speakRate: number
  fillerCount: number
  longPauseCount: number
}

/** 分析报告（status=FINISHED 时随会话详情返回） */
export interface InterviewReport {
  totalScore: number
  dimensions: InterviewDimensions
  transcript: string
  sentenceFeedback: InterviewSentenceFeedback[]
  suggestions: string[]
  metrics: InterviewMetrics
}

/** GET /interview/sessions/{id} 会话详情 */
export interface InterviewSessionDetail {
  sessionId: number
  status: InterviewSessionStatus
  /** status=FAILED 时后端给出的失败原因 */
  failReason?: string
  question: InterviewSessionQuestion
  /** status=FINISHED 时存在 */
  report?: InterviewReport
}

/** GET /interview/sessions 分页列表项 */
export interface InterviewSessionListItem {
  id: number
  questionId: number
  questionContent: string
  status: InterviewSessionStatus
  /** 提交时间；尚未提交（CREATED）时后端可能给 null */
  submittedAt: string | null
  createTime: string
}

/** GET /interview/sessions?page=&size= 分页响应（items + total，page 从 1） */
export interface InterviewSessionPage {
  items: InterviewSessionListItem[]
  total: number
}
