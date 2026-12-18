/**
 * 知识库管理后台类型：字段口径唯一来源为
 * 《知识库建设_00_共同契约与集成分支流程》§6～§11。
 *
 * 约定：
 * - 契约里有的字段必须照抄命名（camelCase JSON）；
 * - 契约没定义的统计字段（documentCount / questionCount / timeline / fullText）
 *   一律标为可选，页面拿不到就显示「—」，不编造数字；
 * - 上面这些字段在集成分支的后端 VO 里确实不存在（已逐字段核对
 *   KbVO / DocVO / ChunkVO / KpVO / QuestionVO / ImportResult / RebuildResp），
 *   所以页面一律走「缺失即未知」的降级展示。
 */

/** 分页返回结构（契约 §5.3） */
export interface PageData<T> {
  list: T[]
  total: number
  page_num: number
  page_size: number
}

/** 文档处理状态（契约 §9.1） */
export type DocProcessStatus =
  | 'UPLOADED'
  | 'PARSING'
  | 'SPLITTING'
  | 'EMBEDDING'
  | 'READY'
  | 'FAILED'

/** 发布状态（契约 §9.2） */
export type PublishStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'

/** 文档类型（契约 §9.3） */
export type DocType =
  | 'SYLLABUS'
  | 'TEXTBOOK'
  | 'LECTURE'
  | 'KNOWLEDGE_CARD'
  | 'PAST_EXAM'
  | 'OTHER'

/** 权威级别（契约 §9.4） */
export type Authority = 'OFFICIAL' | 'UNIVERSITY' | 'TEAM_REVIEWED' | 'PERSONAL'

/** 题目类型（契约 §9.5） */
export type QuestionType =
  | 'SINGLE_CHOICE'
  | 'MULTIPLE_CHOICE'
  | 'TRUE_FALSE'
  | 'SHORT_ANSWER'
  | 'CALCULATION'
  | 'PROOF'

/** 难度（契约 §9.6） */
export type Difficulty = 'EASY' | 'MEDIUM' | 'HARD'

/** 审题状态（契约 §9.7） */
export type ReviewStatus = 'DRAFT' | 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED'

/** 文档与知识点关系类型（契约 §7.4） */
export type KnowledgeRelationType = 'PRIMARY' | 'PREREQUISITE' | 'RELATED'

/** 知识点覆盖状态（取自成员 C 文档 §12：无资料 / 有资料无题 / 完整） */
export type KnowledgeCoverage = 'EMPTY' | 'DOC_ONLY' | 'COMPLETE'

/** 知识库（契约 §11.1；已发布数/失败数后端 KbVO 未返回，缺失即显示「—」） */
export interface KnowledgeBase {
  id: number
  name: string
  subject: string
  description: string | null
  /** 1=公开，0=私有 */
  visibility: number
  publishStatus?: PublishStatus
  docCount?: number
  /** 后端 KbVO 未返回，保持可选 */
  publishedCount?: number
  /** 后端 KbVO 未返回，保持可选 */
  failedCount?: number
  /** 启用状态（后端 KbVO 有返回） */
  status?: number
  createTime?: string
  updateTime?: string
}

/** 知识点（契约 §11.2；documentCount / questionCount 后端 KpVO 未返回） */
export interface KnowledgePoint {
  id: number
  code: string
  subject: string
  parentId: number | null
  name: string
  aliases?: string[] | null
  description: string | null
  /** 考试要求（后端 KpVO 有返回） */
  examRequirement?: string | null
  difficulty: Difficulty | null
  sort: number
  status: number
  version: number
  /** 后端未返回：页面显示「未知」 */
  documentCount?: number
  /** 后端未返回：页面显示「未知」 */
  questionCount?: number
  children?: KnowledgePoint[]
}

/** 文档上绑定的知识点摘要（契约 §11.3） */
export interface DocumentKnowledgePointRef {
  id: number
  code: string
  name: string
}

/** 文档（契约 §11.3） */
export interface KnowledgeDocument {
  id: number
  kbId: number
  originalFilename: string
  fileExt: string
  fileSize: number
  subject: string
  docType: DocType
  knowledgePoints: DocumentKnowledgePointRef[]
  chunkCount: number
  status: DocProcessStatus
  publishStatus: PublishStatus
  errorMsg: string | null
  createTime: string
  updateTime: string
  sourceName?: string | null
  sourceUrl?: string | null
  authority?: Authority | null
  examYear?: number | null
  /** 契约未定义：详情接口返回全文时才有值，否则为 null */
  fullText?: string | null
  /** 契约未定义：处理时间线，服务端未提供时为 null */
  timeline?: DocumentTimelineItem[] | null
}

/** 处理时间线条目（可选扩展） */
export interface DocumentTimelineItem {
  stage: DocProcessStatus
  time: string
  message?: string
}

/** 切片（契约 §11.4；knowledgePointName 为后端 ChunkVO 实际字段） */
export interface DocumentChunk {
  id: number
  chunkIndex: number
  content: string
  knowledgePointId: number | null
  knowledgePointName?: string | null
  pageNo: number | null
  chapter: string | null
  heading: string | null
  contentType: string | null
  milvusId: number | null
}

/** 题目（契约 §11.5） */
export interface QuestionKnowledgePoint {
  id: number
  relationType: KnowledgeRelationType
  code?: string
  name?: string
}

export interface Question {
  id: number
  questionCode: string
  subject: string
  type: QuestionType
  difficulty: Difficulty
  stem: string
  /** 选项 JSON：{ A: '...', B: '...' }；非选择题为 null */
  options: Record<string, string> | null
  answer: string
  explanation: string | null
  knowledgePoints: QuestionKnowledgePoint[]
  reviewStatus: ReviewStatus
  publishStatus: PublishStatus
  version: number
  sourceName?: string | null
  createTime?: string
  updateTime?: string
}

/** 检索测试结果条目（契约 §11.6） */
export interface RetrievalTestItem {
  knowledgePointId: number | null
  knowledgePointName: string | null
  documentId: number
  documentName: string
  chunkId: number
  pageNo: number | null
  score: number
  snippet: string
}

/** 检索测试请求（契约 §11.6） */
export interface RetrievalTestPayload {
  query: string
  topK: number
  subject: string
  knowledgePointIds: number[]
}

/** 右侧标签页（成员 C 文档 §5） */
export type KnowledgeTab = 'documents' | 'points' | 'questions' | 'tasks' | 'retrieval'

/** 处理任务（成员 C 文档 §13；progress 仅在服务端提供时才有值） */export interface ProcessingTask {
  documentId: number
  documentName: string
  stage: DocProcessStatus
  progress: number | null
  retryCount: number
  errorMsg: string | null
  startTime: string
  updateTime: string
}

/* ---------------- 查询与提交载荷 ---------------- */

export interface KnowledgeBaseQuery {
  keyword?: string
  subject?: string
  page_num: number
  page_size: number
}

export interface CreateKnowledgeBasePayload {
  name: string
  subject: string
  description: string
  visibility: number
}

export interface UpdateKnowledgeBasePayload {
  name: string
  subject: string
  description: string
  visibility: number
}

export interface DocumentQuery {
  keyword?: string
  status?: DocProcessStatus | ''
  publishStatus?: PublishStatus | ''
  knowledgePointId?: number | ''
  docType?: DocType | ''
  page_num: number
  page_size: number
}

/** 上传表单（契约 §11.3 上传表单字段，逐字对齐；remark 见成员 C 文档 §9） */
export interface UploadDocumentMeta {
  subject: string
  docType: DocType | ''
  knowledgePointIds: number[]
  sourceName: string
  sourceUrl: string
  authority: Authority | ''
  examYear: number | null
  /** 备注：契约未定义，后端上传接口暂未接收 */
  remark?: string
}

export interface UpdateDocumentPayload {
  docType?: DocType
  subject?: string
  sourceName?: string
  sourceUrl?: string
  authority?: Authority
  examYear?: number | null
}

export interface UpdateChunkPayload {
  content?: string
  knowledgePointId?: number | null
  pageNo?: number | null
  chapter?: string | null
  heading?: string | null
  contentType?: string | null
}

export interface KnowledgePointQuery {
  subject?: string
  tree?: boolean
}

export interface CreateKnowledgePointPayload {
  code: string
  subject: string
  parentId: number | null
  name: string
  aliases: string[]
  description: string
  difficulty: Difficulty | null
  sort: number
}

export interface QuestionQuery {
  keyword?: string
  subject?: string
  knowledgePointId?: number | ''
  type?: QuestionType | ''
  difficulty?: Difficulty | ''
  reviewStatus?: ReviewStatus | ''
  publishStatus?: PublishStatus | ''
  page_num: number
  page_size: number
}

export interface CreateQuestionPayload {
  questionCode: string
  subject: string
  type: QuestionType
  difficulty: Difficulty
  stem: string
  options: Record<string, string> | null
  answer: string
  explanation: string
  knowledgePoints: QuestionKnowledgePoint[]
  sourceName: string
}

/** 批量导入结果（后端 ImportResult(created, updated, skipped, errors) 逐字对齐） */
export interface ImportResult {
  created: number
  updated: number
  skipped: number
  errors: string[]
}

/** 批量审核/发布结果：逐题处理，失败项不阻断其他合法题目 */
export interface BatchQuestionResult {
  requested: number
  processed: number
  skipped: number
  errors: string[]
}

/** 重建向量结果（后端 RebuildResp(documentCount)） */
export interface RebuildResult {
  documentCount: number
}
