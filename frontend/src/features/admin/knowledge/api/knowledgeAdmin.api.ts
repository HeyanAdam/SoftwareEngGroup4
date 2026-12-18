/**
 * 知识库管理后台 API 客户端（成员 C 文档 §17）
 *
 * 规则：
 * 1. 路径只在这里定义，组件不写 URL；
 * 2. 一律走 /api/v1/admin + 后台 token（sa_admin_token），绝不碰学生端 sa_token；
 * 3. 第二阶段已切真实接口（B 的 PR #60 已合入集成分支）：KNOWLEDGE_ADMIN_MOCK = false，
 *    Mock 保留作 403/500/超时/零命中的场景演示与单测夹具，不再参与线上请求。
 * 4. 字段口径按后端真实 VO 对齐：reparse 返回 null、rebuild 返回 {documentCount}、
 *    导入接口收裸文本、ImportResult 为 {created,updated,skipped,errors}、
 *    知识库/文档/题目列表只支持 page/size（含少量状态参数），其余筛选走本地过滤。
 */
import { adminDel, adminGet, adminPost, adminPut, adminRequest } from '../../../../shared/api/request'
import type { ApiResult } from '../../../../shared/types/auth'
import { knowledgeAdminMock } from './knowledgeAdmin.mock'
import type {
  BatchQuestionResult,
  CreateKnowledgeBasePayload,
  CreateKnowledgePointPayload,
  CreateQuestionPayload,
  DocumentChunk,
  DocumentQuery,
  ImportResult,
  KnowledgeBase,
  KnowledgeBaseQuery,
  KnowledgeDocument,
  KnowledgePoint,
  KnowledgePointQuery,
  PageData,
  Question,
  QuestionQuery,
  RetrievalTestItem,
  RetrievalTestPayload,
  RebuildResult,
  UploadDocumentMeta,
  UpdateChunkPayload,
  UpdateDocumentPayload,
} from '../types'

/** 阶段开关：true = Mock；已切真实接口，保留开关便于断网演示 */
export const KNOWLEDGE_ADMIN_MOCK = false

/** 契约 §11 的管理端路径（相对 /api/v1/admin） */
export const KNOWLEDGE_ADMIN_PATHS = {
  bases: '/knowledge-bases',
  base: (id: number) => `/knowledge-bases/${id}`,
  documents: (kbId: number) => `/knowledge-bases/${kbId}/documents`,
  document: (id: number) => `/knowledge-documents/${id}`,
  documentKnowledgePoints: (id: number) => `/knowledge-documents/${id}/knowledge-points`,
  chunks: (id: number) => `/knowledge-documents/${id}/chunks`,
  chunk: (id: number, chunkId: number) => `/knowledge-documents/${id}/chunks/${chunkId}`,
  publish: (id: number) => `/knowledge-documents/${id}/publish`,
  unpublish: (id: number) => `/knowledge-documents/${id}/unpublish`,
  reparse: (id: number) => `/knowledge-documents/${id}/reparse`,
  rebuild: (kbId: number) => `/knowledge-bases/${kbId}/rebuild-vectors`,
  retrievalTest: (kbId: number) => `/knowledge-bases/${kbId}/retrieval-test`,
  knowledgePoints: '/knowledge-points',
  knowledgePoint: (id: number) => `/knowledge-points/${id}`,
  knowledgePointImport: '/knowledge-points/import',
  questions: '/questions',
  question: (id: number) => `/questions/${id}`,
  questionImport: '/questions/import',
  approveQuestion: (id: number) => `/questions/${id}/approve`,
  publishQuestion: (id: number) => `/questions/${id}/publish`,
  batchApproveQuestion: '/questions/batch-approve',
  batchPublishQuestion: '/questions/batch-publish',
} as const

/**
 * 列表接口兼容：契约 §5.3 是 {list,total,page_num,page_size}，
 * 但切片这类接口后端可能直接给数组，这里统一收敛成分页结构，页面只认一种形状。
 */
export function normalizePage<T>(
  data: PageData<T> | T[] | null | undefined,
  fallbackPageNum = 1,
  fallbackPageSize = 20,
): PageData<T> {
  if (Array.isArray(data)) {
    return {
      list: data,
      total: data.length,
      page_num: fallbackPageNum,
      page_size: data.length || fallbackPageSize,
    }
  }
  if (!data) {
    return { list: [], total: 0, page_num: fallbackPageNum, page_size: fallbackPageSize }
  }
  return {
    list: data.list ?? [],
    total: data.total ?? 0,
    page_num: data.page_num ?? fallbackPageNum,
    page_size: data.page_size ?? fallbackPageSize,
  }
}

/** 导入结果收敛：后端 ImportResult 只有 created/updated/skipped/errors，缺字段一律当 0 */
export function normalizeImportResult(data: ImportResult | null | undefined): ImportResult {
  return {
    created: data?.created ?? 0,
    updated: data?.updated ?? 0,
    skipped: data?.skipped ?? 0,
    errors: Array.isArray(data?.errors) ? data.errors : [],
  }
}

/** 管理端 multipart：request.ts 里的 upload() 走学生 token，这里必须用后台实例 */
async function adminUpload<T>(
  url: string,
  formData: FormData,
  onProgress?: UploadProgressHandler,
  signal?: AbortSignal,
): Promise<T> {
  const response = await adminRequest.post<ApiResult<T>>(url, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    signal,
    onUploadProgress: (event) => {
      if (!onProgress) return
      const total = event.total ?? 0
      if (total > 0) {
        onProgress(Math.min(100, Math.round((event.loaded / total) * 100)))
      }
    },
  })
  return response.data.data
}

/* ---------------- 知识库 ---------------- */

export function listKnowledgeBases(query: KnowledgeBaseQuery): Promise<PageData<KnowledgeBase>> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.listKnowledgeBases(query)
  // 后端 KbAdminController.list 只接受 page/size，keyword 由页面本地过滤
  return adminGet<PageData<KnowledgeBase>>(KNOWLEDGE_ADMIN_PATHS.bases, {
    params: { page: query.page_num, size: query.page_size },
  }).then((data) => normalizePage(data, query.page_num, query.page_size))
}

export function createKnowledgeBase(payload: CreateKnowledgeBasePayload): Promise<KnowledgeBase> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.createKnowledgeBase(payload)
  return adminPost<KnowledgeBase>(KNOWLEDGE_ADMIN_PATHS.bases, payload)
}

export function getKnowledgeBase(id: number): Promise<KnowledgeBase> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.getKnowledgeBase(id)
  return adminGet<KnowledgeBase>(KNOWLEDGE_ADMIN_PATHS.base(id))
}

export function updateKnowledgeBase(
  id: number,
  payload: CreateKnowledgeBasePayload,
): Promise<KnowledgeBase> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.updateKnowledgeBase(id, payload)
  return adminPut<KnowledgeBase>(KNOWLEDGE_ADMIN_PATHS.base(id), payload)
}

export function removeKnowledgeBase(id: number): Promise<null> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.removeKnowledgeBase(id)
  return adminDel<null>(KNOWLEDGE_ADMIN_PATHS.base(id))
}

/* ---------------- 文档 ---------------- */

export function listDocuments(
  kbId: number,
  query: DocumentQuery,
): Promise<PageData<KnowledgeDocument>> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.listDocuments(kbId, query)
  // 后端 DocumentAdminController.list 只接受 page/size，其余筛选项由页面本地过滤
  return adminGet<PageData<KnowledgeDocument>>(KNOWLEDGE_ADMIN_PATHS.documents(kbId), {
    params: { page: query.page_num, size: query.page_size },
  }).then((data) => normalizePage(data, query.page_num, query.page_size))
}

/** 上传进度回调：0～100 */
export type UploadProgressHandler = (percent: number) => void

/** 上传单份文档：字段名与契约 §11.3 上传表单逐字一致 */
export function uploadDocument(
  kbId: number,
  file: File,
  meta: UploadDocumentMeta,
  onProgress?: UploadProgressHandler,
  signal?: AbortSignal,
): Promise<KnowledgeDocument> {
  if (KNOWLEDGE_ADMIN_MOCK) {
    return knowledgeAdminMock.uploadDocument(kbId, { name: file.name, size: file.size }, meta, onProgress)
  }
  const formData = new FormData()
  formData.append('file', file)
  formData.append('subject', meta.subject)
  if (meta.docType) formData.append('docType', meta.docType)
  meta.knowledgePointIds.forEach((id) => formData.append('knowledgePointIds', String(id)))
  formData.append('sourceName', meta.sourceName)
  formData.append('sourceUrl', meta.sourceUrl)
  if (meta.authority) formData.append('authority', meta.authority)
  if (meta.examYear !== null) formData.append('examYear', String(meta.examYear))
  // 契约未定义 remark：这里照成员 C 文档 §9 提交，后端暂未接收（不会落库）
  if (meta.remark) formData.append('remark', meta.remark)
  return adminUpload<KnowledgeDocument>(KNOWLEDGE_ADMIN_PATHS.documents(kbId), formData, onProgress, signal)
}

export function getDocument(docId: number): Promise<KnowledgeDocument> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.getDocument(docId)
  return adminGet<KnowledgeDocument>(KNOWLEDGE_ADMIN_PATHS.document(docId))
}

export function updateDocument(
  docId: number,
  payload: UpdateDocumentPayload,
): Promise<KnowledgeDocument> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.updateDocument(docId, payload)
  return adminPut<KnowledgeDocument>(KNOWLEDGE_ADMIN_PATHS.document(docId), payload)
}

export function updateDocumentKnowledgePoints(
  docId: number,
  knowledgePointIds: number[],
): Promise<KnowledgeDocument> {
  if (KNOWLEDGE_ADMIN_MOCK) {
    return knowledgeAdminMock.updateDocumentKnowledgePoints(docId, knowledgePointIds)
  }
  return adminPut<KnowledgeDocument>(KNOWLEDGE_ADMIN_PATHS.documentKnowledgePoints(docId), {
    knowledgePointIds,
  })
}

/** 重新解析：后端返回 R<Void>，调用方只按「已提交」处理，不期待文档对象 */
export function reparseDocument(docId: number): Promise<null> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.reparseDocument(docId).then(() => null)
  return adminPost<null>(KNOWLEDGE_ADMIN_PATHS.reparse(docId)).then(() => null)
}

export function publishDocument(docId: number): Promise<KnowledgeDocument> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.publishDocument(docId)
  return adminPost<KnowledgeDocument>(KNOWLEDGE_ADMIN_PATHS.publish(docId))
}

export function unpublishDocument(docId: number): Promise<KnowledgeDocument> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.unpublishDocument(docId)
  return adminPost<KnowledgeDocument>(KNOWLEDGE_ADMIN_PATHS.unpublish(docId))
}

export function removeDocument(docId: number): Promise<null> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.removeDocument(docId)
  return adminDel<null>(KNOWLEDGE_ADMIN_PATHS.document(docId))
}

export function listChunks(docId: number): Promise<PageData<DocumentChunk>> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.listChunks(docId)
  return adminGet<PageData<DocumentChunk> | DocumentChunk[]>(
    KNOWLEDGE_ADMIN_PATHS.chunks(docId),
  ).then((data) => normalizePage(data, 1, 100))
}

export function updateChunk(
  docId: number,
  chunkId: number,
  payload: UpdateChunkPayload,
): Promise<DocumentChunk> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.updateChunk(docId, chunkId, payload)
  return adminPut<DocumentChunk>(KNOWLEDGE_ADMIN_PATHS.chunk(docId, chunkId), payload)
}

/* ---------------- 知识点 ---------------- */

export function listKnowledgePoints(query: KnowledgePointQuery): Promise<KnowledgePoint[]> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.listKnowledgePoints(query)
  return adminGet<KnowledgePoint[]>(KNOWLEDGE_ADMIN_PATHS.knowledgePoints, {
    params: { subject: query.subject || undefined, tree: query.tree },
  })
}

export function createKnowledgePoint(
  payload: CreateKnowledgePointPayload,
): Promise<KnowledgePoint> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.createKnowledgePoint(payload)
  return adminPost<KnowledgePoint>(KNOWLEDGE_ADMIN_PATHS.knowledgePoints, payload)
}

export function updateKnowledgePoint(
  id: number,
  payload: Partial<KnowledgePoint>,
): Promise<KnowledgePoint> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.updateKnowledgePoint(id, payload)
  return adminPut<KnowledgePoint>(KNOWLEDGE_ADMIN_PATHS.knowledgePoint(id), payload)
}

/** 导入知识点：后端 @RequestBody String（裸文本），JSON 数组或含 items 的 YAML */
export function importKnowledgePoints(text: string): Promise<ImportResult> {
  if (KNOWLEDGE_ADMIN_MOCK) {
    return knowledgeAdminMock.importKnowledgePoints(text).then(normalizeImportResult)
  }
  return adminPost<ImportResult>(KNOWLEDGE_ADMIN_PATHS.knowledgePointImport, text, {
    headers: { 'Content-Type': 'text/plain;charset=UTF-8' },
  }).then(normalizeImportResult)
}

/* ---------------- 题库 ---------------- */

export function listQuestions(query: QuestionQuery): Promise<PageData<Question>> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.listQuestions(query)
  // 后端 QuestionAdminController.list 支持 subject/reviewStatus/publishStatus，其余本地过滤
  return adminGet<PageData<Question>>(KNOWLEDGE_ADMIN_PATHS.questions, {
    params: {
      subject: query.subject || undefined,
      reviewStatus: query.reviewStatus || undefined,
      publishStatus: query.publishStatus || undefined,
      page: query.page_num,
      size: query.page_size,
    },
  }).then((data) => normalizePage(data, query.page_num, query.page_size))
}

export function getQuestion(id: number): Promise<Question> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.getQuestion(id)
  return adminGet<Question>(KNOWLEDGE_ADMIN_PATHS.question(id))
}

export function createQuestion(payload: CreateQuestionPayload): Promise<Question> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.createQuestion(payload)
  return adminPost<Question>(KNOWLEDGE_ADMIN_PATHS.questions, payload)
}

export function updateQuestion(
  id: number,
  payload: Partial<CreateQuestionPayload>,
): Promise<Question> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.updateQuestion(id, payload)
  return adminPut<Question>(KNOWLEDGE_ADMIN_PATHS.question(id), payload)
}

/** 导入题目：后端同样 @RequestBody String（裸文本） */
export function importQuestions(text: string): Promise<ImportResult> {
  if (KNOWLEDGE_ADMIN_MOCK) {
    return knowledgeAdminMock.importQuestions(text).then(normalizeImportResult)
  }
  return adminPost<ImportResult>(KNOWLEDGE_ADMIN_PATHS.questionImport, text, {
    headers: { 'Content-Type': 'text/plain;charset=UTF-8' },
  }).then(normalizeImportResult)
}

export function approveQuestion(id: number): Promise<Question> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.approveQuestion(id)
  return adminPost<Question>(KNOWLEDGE_ADMIN_PATHS.approveQuestion(id))
}

export function publishQuestion(id: number): Promise<Question> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.publishQuestion(id)
  return adminPost<Question>(KNOWLEDGE_ADMIN_PATHS.publishQuestion(id))
}

export function batchApproveQuestions(ids: number[]): Promise<BatchQuestionResult> {
  if (KNOWLEDGE_ADMIN_MOCK) {
    const requested = new Set(ids).size
    return Promise.resolve({ requested, processed: requested, skipped: 0, errors: [] })
  }
  return adminPost<BatchQuestionResult>(KNOWLEDGE_ADMIN_PATHS.batchApproveQuestion, { ids })
}

export function batchPublishQuestions(ids: number[]): Promise<BatchQuestionResult> {
  if (KNOWLEDGE_ADMIN_MOCK) {
    const requested = new Set(ids).size
    return Promise.resolve({ requested, processed: requested, skipped: 0, errors: [] })
  }
  return adminPost<BatchQuestionResult>(KNOWLEDGE_ADMIN_PATHS.batchPublishQuestion, { ids })
}

export function removeQuestion(id: number): Promise<null> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.removeQuestion(id)
  return adminDel<null>(KNOWLEDGE_ADMIN_PATHS.question(id))
}

/* ---------------- 向量与检索测试 ---------------- */

/** 重建向量：后端返回 RebuildResp(documentCount)，重建是同步执行的 */
export function rebuildVectors(kbId: number): Promise<RebuildResult> {
  if (KNOWLEDGE_ADMIN_MOCK) {
    return knowledgeAdminMock.rebuildVectors(kbId).then(() => ({ documentCount: 0 }))
  }
  return adminPost<RebuildResult>(KNOWLEDGE_ADMIN_PATHS.rebuild(kbId)).then((data) => ({
    documentCount: data?.documentCount ?? 0,
  }))
}

export function retrievalTest(
  kbId: number,
  payload: RetrievalTestPayload,
): Promise<{ items: RetrievalTestItem[] }> {
  if (KNOWLEDGE_ADMIN_MOCK) return knowledgeAdminMock.retrievalTest(kbId, payload)
  return adminPost<{ items: RetrievalTestItem[] }>(
    KNOWLEDGE_ADMIN_PATHS.retrievalTest(kbId),
    payload,
  ).then((data) => ({ items: data?.items ?? [] }))
}
