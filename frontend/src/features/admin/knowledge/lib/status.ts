/**
 * 状态与枚举的展示口径：文案、色系、选项列表全部集中在这里，
 * 组件不允许各自写一份中文映射（成员 C 文档 §10）。
 */
import type {
  Authority,
  Difficulty,
  DocProcessStatus,
  DocType,
  KnowledgeCoverage,
  PublishStatus,
  QuestionType,
  ReviewStatus,
} from '../types'

/** el-tag 支持的语义色 */
export type TagTone = 'info' | 'warning' | 'success' | 'danger'

export interface StatusMeta {
  label: string
  tone: TagTone
}

/** 文档处理状态（成员 C 文档 §10 表格，逐行对齐） */
export const DOC_STATUS_META: Record<DocProcessStatus, StatusMeta> = {
  UPLOADED: { label: '已上传', tone: 'info' },
  PARSING: { label: '解析中', tone: 'warning' },
  SPLITTING: { label: '切片中', tone: 'warning' },
  EMBEDDING: { label: '向量化中', tone: 'warning' },
  READY: { label: '已就绪', tone: 'success' },
  FAILED: { label: '失败', tone: 'danger' },
}

/** 处于处理中的状态：轮询只对这些文档开启 */
export const PROCESSING_STATUSES: DocProcessStatus[] = [
  'UPLOADED',
  'PARSING',
  'SPLITTING',
  'EMBEDDING',
]

/** 发布状态（契约 §9.2 的取值 + 成员 C 文档 §10 文案） */
export const PUBLISH_STATUS_LABEL: Record<PublishStatus, string> = {
  DRAFT: '未发布',
  PUBLISHED: '已发布',
  ARCHIVED: '已归档',
}

/** 发布状态色系：未发布不能用 success 色，否则和「已就绪」混淆 */
export const PUBLISH_STATUS_TONE: Record<PublishStatus, TagTone> = {
  DRAFT: 'info',
  PUBLISHED: 'success',
  ARCHIVED: 'warning',
}

/** 文档类型（契约 §9.3） */
export const DOC_TYPE_LABEL: Record<DocType, string> = {
  SYLLABUS: '考试大纲',
  TEXTBOOK: '教材',
  LECTURE: '讲义',
  KNOWLEDGE_CARD: '知识卡',
  PAST_EXAM: '真题',
  OTHER: '其他',
}

export const DOC_TYPE_OPTIONS: Array<{ value: DocType; label: string }> = (
  Object.keys(DOC_TYPE_LABEL) as DocType[]
).map((value) => ({ value, label: DOC_TYPE_LABEL[value] }))

/**
 * 科目下拉：显示名与入库值分开，「数学」入库为「数学一」，
 * 与既有知识点、文档和科目识别的口径一致（后端 KnowledgeConstants.SUBJECTS）。
 */
export const SUBJECT_OPTIONS: Array<{ label: string; value: string }> = [
  { label: '数学', value: '数学一' },
  { label: '计算机网络', value: '计算机网络' },
  { label: '计算机操作系统', value: '计算机操作系统' },
  { label: '计算机组成原理', value: '计算机组成原理' },
  { label: '数据结构', value: '数据结构' },
]

/** 权威级别（契约 §9.4）：成员 C 文档 §9 只列了三档，PERSONAL 也保留入口 */
export const AUTHORITY_LABEL: Record<Authority, string> = {
  OFFICIAL: '官方',
  UNIVERSITY: '学校',
  TEAM_REVIEWED: '团队整理',
  PERSONAL: '个人',
}

export const AUTHORITY_OPTIONS: Array<{ value: Authority; label: string }> = (
  Object.keys(AUTHORITY_LABEL) as Authority[]
).map((value) => ({ value, label: AUTHORITY_LABEL[value] }))

/** 题目类型（契约 §9.5） */
export const QUESTION_TYPE_LABEL: Record<QuestionType, string> = {
  SINGLE_CHOICE: '单选',
  MULTIPLE_CHOICE: '多选',
  TRUE_FALSE: '判断',
  SHORT_ANSWER: '简答',
  CALCULATION: '计算',
  PROOF: '证明',
}

export const QUESTION_TYPE_OPTIONS: Array<{ value: QuestionType; label: string }> = (
  Object.keys(QUESTION_TYPE_LABEL) as QuestionType[]
).map((value) => ({ value, label: QUESTION_TYPE_LABEL[value] }))

/** 难度（契约 §9.6） */
export const DIFFICULTY_LABEL: Record<Difficulty, string> = {
  EASY: '易',
  MEDIUM: '中',
  HARD: '难',
}

export const DIFFICULTY_OPTIONS: Array<{ value: Difficulty; label: string }> = (
  Object.keys(DIFFICULTY_LABEL) as Difficulty[]
).map((value) => ({ value, label: DIFFICULTY_LABEL[value] }))

/** 审题状态（契约 §9.7） */
export const REVIEW_STATUS_LABEL: Record<ReviewStatus, string> = {
  DRAFT: '草稿',
  PENDING_REVIEW: '待审核',
  APPROVED: '已通过',
  REJECTED: '已驳回',
}

export const REVIEW_STATUS_TONE: Record<ReviewStatus, TagTone> = {
  DRAFT: 'info',
  PENDING_REVIEW: 'warning',
  APPROVED: 'success',
  REJECTED: 'danger',
}

/** 知识点覆盖状态（成员 C 文档 §12） */
export const COVERAGE_LABEL: Record<KnowledgeCoverage, string> = {
  EMPTY: '无资料',
  DOC_ONLY: '有资料无题',
  COMPLETE: '完整',
}

export const COVERAGE_TONE: Record<KnowledgeCoverage, TagTone> = {
  EMPTY: 'danger',
  DOC_ONLY: 'warning',
  COMPLETE: 'success',
}

/**
 * 覆盖状态判定：只看服务端给的计数，计数缺失时返回 null（表示「未知」），
 * 不能因为拿不到数字就当成「无资料」。
 */
export function resolveCoverage(
  documentCount: number | undefined,
  questionCount: number | undefined,
): KnowledgeCoverage | null {
  if (typeof documentCount !== 'number') return null
  if (documentCount <= 0) return 'EMPTY'
  if (typeof questionCount !== 'number') return null
  return questionCount > 0 ? 'COMPLETE' : 'DOC_ONLY'
}

/** 文件大小格式化：表格里不能直接显示字节数 */
export function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`
}

/** 时间展示：服务端给 ISO 8601 +08:00，原样截断到分钟即可，不猜时区 */
export function formatTime(value: string | null | undefined): string {
  if (!value) return '—'
  const matched = /^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2})/.exec(value)
  if (matched) return `${matched[1]} ${matched[2]}`
  return value
}
