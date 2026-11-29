/**
 * 列表筛选降级（成员 C 文档 §8 的筛选条件）
 *
 * 后端管理接口现状（已对集成分支源码逐条核对）：
 * - 知识库列表：只接受 page/size，没有 keyword/subject；
 * - 文档列表：只接受 page/size，没有关键词/状态/发布状态/知识点/文档类型；
 * - 题目列表：只接受 page/size/subject/reviewStatus/publishStatus。
 * 所以这几项筛选只能在前端对**当前已加载的一页**做本地过滤，页面必须提示这一点，
 * 不能假装服务端全量筛选。
 */
import type {
  DocumentQuery,
  KnowledgeBase,
  KnowledgeDocument,
  Question,
  QuestionQuery,
} from '../types'

function includesText(haystack: Array<string | null | undefined>, keyword: string): boolean {
  const needle = keyword.trim().toLowerCase()
  if (!needle) return true
  return haystack.some((item) => (item ?? '').toLowerCase().includes(needle))
}

export function filterKnowledgeBases(list: KnowledgeBase[], keyword: string): KnowledgeBase[] {
  if (!keyword.trim()) return list
  return list.filter((base) => includesText([base.name, base.subject, base.description], keyword))
}

/** 文档筛选中服务端不支持的项 */
export function hasDocumentLocalFilters(query: DocumentQuery): boolean {
  return Boolean(
    query.keyword ||
      query.status ||
      query.publishStatus ||
      query.knowledgePointId !== '' ||
      query.docType,
  )
}

export function filterDocuments(list: KnowledgeDocument[], query: DocumentQuery): KnowledgeDocument[] {
  return list.filter((doc) => {
    if (query.status && doc.status !== query.status) return false
    if (query.publishStatus && doc.publishStatus !== query.publishStatus) return false
    if (query.docType && doc.docType !== query.docType) return false
    if (query.knowledgePointId !== '' && !doc.knowledgePoints.some((p) => p.id === query.knowledgePointId)) {
      return false
    }
    return includesText([doc.originalFilename, doc.sourceName], query.keyword ?? '')
  })
}

/** 题目筛选中服务端不支持的项 */
export function hasQuestionLocalFilters(query: QuestionQuery): boolean {
  return Boolean(
    query.keyword || query.knowledgePointId !== '' || query.type || query.difficulty,
  )
}

export function filterQuestions(list: Question[], query: QuestionQuery): Question[] {
  return list.filter((question) => {
    if (query.type && question.type !== query.type) return false
    if (query.difficulty && question.difficulty !== query.difficulty) return false
    if (
      query.knowledgePointId !== '' &&
      !question.knowledgePoints.some((p) => p.id === query.knowledgePointId)
    ) {
      return false
    }
    return includesText([question.questionCode, question.stem], query.keyword ?? '')
  })
}
