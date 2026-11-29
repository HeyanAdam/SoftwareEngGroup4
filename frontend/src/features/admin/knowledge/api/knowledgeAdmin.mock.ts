/**
 * 知识库管理后台 Mock 数据源（成员 C 文档 §18）。
 *
 * 覆盖场景通过 localStorage 键 `kb_admin_mock_scenario` 切换：
 *   normal | empty | forbidden | server-error | timeout | zero-hit
 * 页面代码不感知场景，切换真实 API 时只需把 `knowledgeAdmin.api.ts` 的
 * KNOWLEDGE_ADMIN_MOCK 改成 false，组件与类型都不用改。
 */
import { ApiError } from '../../../../shared/api/request'
import type {
  CreateKnowledgeBasePayload,
  CreateKnowledgePointPayload,
  CreateQuestionPayload,
  DocProcessStatus,
  DocType,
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
  UploadDocumentMeta,
  UpdateDocumentPayload,
} from '../types'
import { flattenTree, buildKnowledgePointTree } from '../lib/tree'

export const MOCK_SCENARIO_STORAGE_KEY = 'kb_admin_mock_scenario'

export type MockScenario =
  | 'normal'
  | 'empty'
  | 'forbidden'
  | 'server-error'
  | 'timeout'
  | 'zero-hit'

/** 测试里把它置 0，避免真实等待 */
let mockDelayMs = 260

export function setMockDelay(ms: number): void {
  mockDelayMs = ms
}

function scenario(): MockScenario {
  const raw = localStorage.getItem(MOCK_SCENARIO_STORAGE_KEY)
  if (
    raw === 'empty' ||
    raw === 'forbidden' ||
    raw === 'server-error' ||
    raw === 'timeout' ||
    raw === 'zero-hit'
  ) {
    return raw
  }
  return 'normal'
}

function delay(): Promise<void> {
  if (mockDelayMs <= 0) return Promise.resolve()
  return new Promise((resolve) => {
    setTimeout(resolve, mockDelayMs)
  })
}

/** 场景级故障：403 无接口权限、500 服务端异常、超时（前端应给出可读原因） */
async function guard(): Promise<void> {
  await delay()
  const current = scenario()
  if (current === 'forbidden') {
    throw new ApiError({ message: '无接口权限（kb:view）', code: 10008, httpStatus: 403 })
  }
  if (current === 'server-error') {
    throw new ApiError({ message: '服务端异常，请稍后重试', code: 90000, httpStatus: 500 })
  }
  if (current === 'timeout') {
    throw new ApiError({ message: 'Embedding API 超时，请检查 EMBEDDING_BASE_URL、API Key 和网络', code: 0, httpStatus: 0 })
  }
}

/** 生成 Asia/Shanghai 的时间串：先按 +08:00 偏移换算，再拼回时区后缀，避免把 UTC 当本地时间 */
function isoTime(minutesAgo: number): string {
  const epoch = Date.parse('2026-11-28T15:00:00+08:00') - minutesAgo * 60_000
  const shanghai = new Date(epoch + 8 * 3600_000).toISOString().slice(0, 19)
  return `${shanghai}+08:00`
}

function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T
}

/* ---------------- 种子数据 ---------------- */

let knowledgeBases: KnowledgeBase[] = [
  {
    id: 1,
    name: '考研数学一',
    subject: '数学一',
    description: '数学一公共知识库，面向 2027 考研答疑。',
    visibility: 1,
    publishStatus: 'PUBLISHED',
    docCount: 6,
    publishedCount: 2,
    failedCount: 3,
    createTime: isoTime(60 * 24 * 7),
    updateTime: isoTime(12),
  },
  {
    id: 2,
    name: '线性代数专项',
    subject: '数学一',
    description: '线代专题补充库，仅团队内部可见。',
    visibility: 0,
    publishStatus: 'DRAFT',
    docCount: 2,
    publishedCount: 0,
    failedCount: 0,
    createTime: isoTime(60 * 24 * 3),
    updateTime: isoTime(60 * 5),
  },
]

function point(
  id: number,
  code: string,
  parentId: number | null,
  name: string,
  sort: number,
  documentCount: number,
  questionCount: number,
  difficulty: KnowledgePoint['difficulty'] = 'MEDIUM',
): KnowledgePoint {
  return {
    id,
    code,
    subject: '数学一',
    parentId,
    name,
    aliases: name.includes('拉格朗日') ? ['拉格朗日定理', 'Lagrange中值定理'] : [],
    description: '',
    difficulty,
    sort,
    status: 1,
    version: 0,
    documentCount,
    questionCount,
  }
}

/** 6 层知识点树：数学一 → 高等数学 → 微分中值定理 → 拉格朗日中值定理 → 推论 → 应用 */
let knowledgePoints: KnowledgePoint[] = [
    point(1, 'KP_MATH1_CALC_001', null, '数学一', 10, 6, 20, 'MEDIUM'),
  point(2, 'KP_MATH1_CALC_002', 1, '高等数学', 20, 5, 15),
  point(3, 'KP_MATH1_CALC_003', 2, '微分中值定理', 30, 4, 9),
  point(4, 'KP_MATH1_CALC_004', 3, '罗尔定理', 31, 2, 3, 'EASY'),
  point(5, 'KP_MATH1_CALC_007', 3, '拉格朗日中值定理', 32, 3, 5, 'MEDIUM'),
  point(6, 'KP_MATH1_CALC_008', 5, '拉格朗日定理的推论', 33, 2, 2, 'HARD'),
  point(7, 'KP_MATH1_CALC_009', 6, '推论的应用场景', 34, 1, 1, 'HARD'),
  point(8, 'KP_MATH1_LINALG_001', 1, '线性代数', 40, 2, 4),
  point(9, 'KP_MATH1_LINALG_012', 8, '特征值与特征向量', 41, 2, 4, 'MEDIUM'),
  point(10, 'KP_MATH1_PROB_001', 1, '概率论与数理统计', 50, 1, 1),
  point(11, 'KP_MATH1_PROB_005', 10, '大数定律', 51, 1, 1, 'MEDIUM'),
  point(12, 'KP_MATH1_CALC_010', 2, '定积分应用', 25, 0, 0, 'EASY'),
]

function doc(
  id: number,
  kbId: number,
  filename: string,
  docType: DocType,
  status: DocProcessStatus,
  publishStatus: KnowledgeDocument['publishStatus'],
  chunkCount: number,
  pointIds: number[],
  minutesAgo: number,
  errorMsg: string | null = null,
): KnowledgeDocument {
  return {
    id,
    kbId,
    originalFilename: filename,
    fileExt: filename.slice(filename.lastIndexOf('.') + 1),
    fileSize: 20480 + id * 1024,
    subject: '数学一',
    docType,
    knowledgePoints: pointIds.map((pid) => {
      const found = knowledgePoints.find((item) => item.id === pid)
      return { id: pid, code: found?.code ?? '', name: found?.name ?? `知识点 ${pid}` }
    }),
    chunkCount,
    status,
    publishStatus,
    errorMsg,
    createTime: isoTime(minutesAgo + 4),
    updateTime: isoTime(minutesAgo),
    sourceName: '2027 考研数学一考试大纲',
    sourceUrl: 'https://example.com/math1/syllabus',
    authority: 'TEAM_REVIEWED',
    examYear: 2027,
  }
}

let documents: KnowledgeDocument[] = [
  doc(12, 1, '高数中值定理.md', 'KNOWLEDGE_CARD', 'READY', 'PUBLISHED', 6, [5, 6], 12),
  doc(
    13,
    1,
    '2027考研数学一高等数学第三章微分中值定理与导数的应用完整讲义（团队整理修订版·含罗尔定理拉格朗日中值定理柯西中值定理及全部例题解析）.pdf',
    'LECTURE',
    'READY',
    'DRAFT',
    14,
    [3, 5],
    45,
  ),
  doc(14, 1, '线性代数特征值真题汇编.md', 'PAST_EXAM', 'PARSING', 'DRAFT', 0, [9], 6),
  doc(15, 1, '概率论大数定律知识卡.md', 'KNOWLEDGE_CARD', 'EMBEDDING', 'DRAFT', 0, [11], 3),
  doc(16, 1, '待解析讲义.txt', 'LECTURE', 'UPLOADED', 'DRAFT', 0, [6], 1),
  doc(
    17,
    1,
    '导数应用讲义.docx',
    'LECTURE',
    'FAILED',
    'DRAFT',
    0,
    [5],
    30,
    'Embedding API 超时\n请检查 EMBEDDING_BASE_URL、API Key 和网络',
  ),
  doc(18, 1, '教材扫描件.pdf', 'TEXTBOOK', 'FAILED', 'DRAFT', 0, [2], 90, '文件解析失败：PDF 加密，无法提取文本'),
  doc(19, 1, '旧版大纲.md', 'SYLLABUS', 'FAILED', 'DRAFT', 0, [1], 180, 'Milvus 写入失败：collection 字段维度不一致'),
  doc(20, 2, '线代矩阵秩.md', 'KNOWLEDGE_CARD', 'READY', 'DRAFT', 3, [9], 20),
]

/** 每个就绪文档给几条切片，字段与契约 §11.4 一致 */
let chunks: Record<number, DocumentChunk[]> = {}
documents
  .filter((item) => item.status === 'READY')
  .forEach((item) => {
    const count = item.chunkCount || 3
    chunks[item.id] = Array.from({ length: count }, (_, index) => ({
      id: item.id * 1000 + index + 1,
      chunkIndex: index + 1,
      content: `${item.knowledgePoints[0]?.name ?? '知识点'}（第 ${index + 1} 段）：若函数在闭区间上连续、开区间内可导，则存在一点使导数等于区间端点连线的斜率。`,
      knowledgePointId: item.knowledgePoints[0]?.id ?? null,
      pageNo: index + 3,
      chapter: index < 2 ? '第三章 微分中值定理' : '第三章 导数的应用',
      heading: item.knowledgePoints[0]?.name ?? '未命名小节',
      contentType: index === 0 ? 'DEFINITION' : 'EXAMPLE',
      milvusId: item.id * 1000 + index + 1,
    }))
  })

const QUESTION_TYPES: Question['type'][] = [
  'SINGLE_CHOICE',
  'MULTIPLE_CHOICE',
  'TRUE_FALSE',
  'SHORT_ANSWER',
  'CALCULATION',
  'PROOF',
]
const DIFFICULTIES: Question['difficulty'][] = ['EASY', 'MEDIUM', 'HARD']

let questions: Question[] = Array.from({ length: 20 }, (_, index) => {
  const type = QUESTION_TYPES[index % QUESTION_TYPES.length]
  const pointId = [5, 4, 6, 3, 9, 11][index % 6]
  const reviewStatus: Question['reviewStatus'] =
    index % 5 === 0 ? 'PENDING_REVIEW' : index % 7 === 0 ? 'REJECTED' : 'APPROVED'
  const publishStatus: Question['publishStatus'] =
    reviewStatus === 'APPROVED' && index % 3 !== 0 ? 'PUBLISHED' : 'DRAFT'
  return {
    id: 101 + index,
    questionCode: `Q_MATH1_CALC_007_${String(index + 1).padStart(3, '0')}`,
    subject: '数学一',
    type,
    difficulty: DIFFICULTIES[index % 3],
    stem: `第 ${index + 1} 题：关于拉格朗日中值定理的条件与结论，下列说法正确的是？`,
    options:
      type === 'SINGLE_CHOICE' || type === 'MULTIPLE_CHOICE'
        ? { A: '函数在闭区间连续即可', B: '闭区间连续、开区间可导', C: '只需端点值相等', D: '与连续性无关' }
        : null,
    answer: type === 'SINGLE_CHOICE' ? 'B' : type === 'MULTIPLE_CHOICE' ? 'B,D' : '存在 ξ 使 f′(ξ)=(f(b)−f(a))/(b−a)',
    explanation: '由拉格朗日中值定理的条件与结论直接得到。',
    knowledgePoints: [{ id: pointId, relationType: 'PRIMARY' }],
    reviewStatus,
    publishStatus,
    version: 0,
    sourceName: '团队整理',
    updateTime: isoTime(index + 1),
  }
})

/** 检索测试种子：5 条命中 */
const retrievalSeeds: RetrievalTestItem[] = [
  {
    knowledgePointId: 5,
    knowledgePointName: '拉格朗日中值定理',
    documentId: 12,
    documentName: '高数中值定理.md',
    chunkId: 12001,
    pageNo: 12,
    score: 0.87,
    snippet: '拉格朗日中值定理：若 f 在 [a,b] 连续、在 (a,b) 可导，则存在 ξ∈(a,b)，使 f′(ξ)=(f(b)−f(a))/(b−a)。',
  },
  {
    knowledgePointId: 6,
    knowledgePointName: '拉格朗日定理的推论',
    documentId: 12,
    documentName: '高数中值定理.md',
    chunkId: 12002,
    pageNo: 13,
    score: 0.81,
    snippet: '推论一：若 f′≡0，则 f 为常数；推论二：若 f′>0，则 f 单调递增。',
  },
  {
    knowledgePointId: 3,
    knowledgePointName: '微分中值定理',
    documentId: 13,
    documentName: '2027考研数学一高等数学第三章微分中值定理讲义.pdf',
    chunkId: 13003,
    pageNo: 27,
    score: 0.76,
    snippet: '三大中值定理的对照表：罗尔、拉格朗日、柯西的条件与结论差异。',
  },
  {
    knowledgePointId: 4,
    knowledgePointName: '罗尔定理',
    documentId: 13,
    documentName: '2027考研数学一高等数学第三章微分中值定理讲义.pdf',
    chunkId: 13004,
    pageNo: 31,
    score: 0.72,
    snippet: '罗尔定理是拉格朗日中值定理的特殊情形，要求端点函数值相等。',
  },
  {
    knowledgePointId: 7,
    knowledgePointName: '推论的应用场景',
    documentId: 12,
    documentName: '高数中值定理.md',
    chunkId: 12005,
    pageNo: 15,
    score: 0.64,
    snippet: '利用推论证明不等式：构造函数后判断导数符号即可得到单调性结论。',
  },
]

/* ---------------- Mock 接口实现 ---------------- */

function pageOf<T>(list: T[], pageNum: number, pageSize: number): PageData<T> {
  const start = (pageNum - 1) * pageSize
  return {
    list: clone(list.slice(start, start + pageSize)),
    total: list.length,
    page_num: pageNum,
    page_size: pageSize,
  }
}

/** 每次文档变动后回写知识库统计，列表上的「文档数/已发布/失败」才不会失真 */
function recalcKnowledgeBase(kbId: number): void {
  const target = knowledgeBases.find((item) => item.id === kbId)
  if (!target) return
  const docs = documents.filter((item) => item.kbId === kbId)
  target.docCount = docs.length
  target.publishedCount = docs.filter((item) => item.publishStatus === 'PUBLISHED').length
  target.failedCount = docs.filter((item) => item.status === 'FAILED').length
  target.updateTime = isoTime(0)
}

function requireDocument(docId: number): KnowledgeDocument {
  const found = documents.find((item) => item.id === docId)
  if (!found) {
    throw new ApiError({ message: '文档不存在或已被删除', code: 404, httpStatus: 404 })
  }
  return found
}

function requireQuestion(questionId: number): Question {
  const found = questions.find((item) => item.id === questionId)
  if (!found) {
    throw new ApiError({ message: '题目不存在', code: 404, httpStatus: 404 })
  }
  return found
}

function filterKnowledgePointsByIds(ids: number[]): KnowledgeDocument['knowledgePoints'] {
  return ids.map((id) => {
    const found = knowledgePoints.find((item) => item.id === id)
    return { id, code: found?.code ?? '', name: found?.name ?? `知识点 ${id}` }
  })
}

export const knowledgeAdminMock = {
  async listKnowledgeBases(query: KnowledgeBaseQuery): Promise<PageData<KnowledgeBase>> {
    await guard()
    if (scenario() === 'empty') {
      return { list: [], total: 0, page_num: query.page_num, page_size: query.page_size }
    }
    const keyword = (query.keyword ?? '').trim()
    const filtered = keyword
      ? knowledgeBases.filter((item) => item.name.includes(keyword) || item.subject.includes(keyword))
      : knowledgeBases
    return pageOf(filtered, query.page_num, query.page_size)
  },

  async createKnowledgeBase(payload: CreateKnowledgeBasePayload): Promise<KnowledgeBase> {
    await guard()
    if (!payload.name.trim()) {
      throw new ApiError({ message: '知识库名称必填', code: 10000, httpStatus: 400 })
    }
    if (knowledgeBases.some((item) => item.name === payload.name.trim())) {
      throw new ApiError({ message: '同名知识库已存在，请换一个名称', code: 10000, httpStatus: 400 })
    }
    const created: KnowledgeBase = {
      id: Math.max(0, ...knowledgeBases.map((item) => item.id)) + 1,
      name: payload.name.trim(),
      subject: payload.subject,
      description: payload.description,
      visibility: payload.visibility,
      publishStatus: 'DRAFT',
      docCount: 0,
      publishedCount: 0,
      failedCount: 0,
      createTime: isoTime(0),
      updateTime: isoTime(0),
    }
    knowledgeBases = [created, ...knowledgeBases]
    return clone(created)
  },

  async getKnowledgeBase(id: number): Promise<KnowledgeBase> {
    await guard()
    const found = knowledgeBases.find((item) => item.id === id)
    if (!found) throw new ApiError({ message: '知识库不存在', code: 404, httpStatus: 404 })
    return clone(found)
  },

  async updateKnowledgeBase(id: number, payload: CreateKnowledgeBasePayload): Promise<KnowledgeBase> {
    await guard()
    const found = knowledgeBases.find((item) => item.id === id)
    if (!found) throw new ApiError({ message: '知识库不存在', code: 404, httpStatus: 404 })
    found.name = payload.name.trim()
    found.subject = payload.subject
    found.description = payload.description
    found.visibility = payload.visibility
    found.updateTime = isoTime(0)
    return clone(found)
  },

  async removeKnowledgeBase(id: number): Promise<null> {
    await guard()
    knowledgeBases = knowledgeBases.filter((item) => item.id !== id)
    documents = documents.filter((item) => item.kbId !== id)
    return null
  },

  async listDocuments(kbId: number, query: DocumentQuery): Promise<PageData<KnowledgeDocument>> {
    await guard()
    if (scenario() === 'empty') {
      return { list: [], total: 0, page_num: query.page_num, page_size: query.page_size }
    }
    let filtered = documents.filter((item) => item.kbId === kbId)
    if (query.keyword?.trim()) {
      const keyword = query.keyword.trim()
      filtered = filtered.filter((item) => item.originalFilename.includes(keyword))
    }
    if (query.status) filtered = filtered.filter((item) => item.status === query.status)
    if (query.publishStatus) filtered = filtered.filter((item) => item.publishStatus === query.publishStatus)
    if (query.docType) filtered = filtered.filter((item) => item.docType === query.docType)
    if (typeof query.knowledgePointId === 'number') {
      filtered = filtered.filter((item) =>
        item.knowledgePoints.some((pointRef) => pointRef.id === query.knowledgePointId),
      )
    }
    return pageOf(filtered, query.page_num, query.page_size)
  },

  async uploadDocument(
    kbId: number,
    file: { name: string; size: number },
    meta: UploadDocumentMeta,
    onProgress?: (percent: number) => void,
  ): Promise<KnowledgeDocument> {
    onProgress?.(35)
    await guard()
    onProgress?.(100)
    const created = doc(
      Math.max(0, ...documents.map((item) => item.id)) + 1,
      kbId,
      file.name,
      (meta.docType || 'OTHER') as DocType,
      'UPLOADED',
      'DRAFT',
      0,
      meta.knowledgePointIds,
      0,
    )
    created.fileSize = file.size
    created.sourceName = meta.sourceName
    created.sourceUrl = meta.sourceUrl
    created.authority = meta.authority || null
    created.examYear = meta.examYear
    documents = [created, ...documents]
    recalcKnowledgeBase(kbId)
    return clone(created)
  },

  async getDocument(docId: number): Promise<KnowledgeDocument> {
    await guard()
    return clone(requireDocument(docId))
  },

  async updateDocument(docId: number, payload: UpdateDocumentPayload): Promise<KnowledgeDocument> {
    await guard()
    const target = requireDocument(docId)
    Object.assign(target, payload, { updateTime: isoTime(0) })
    return clone(target)
  },

  async updateDocumentKnowledgePoints(
    docId: number,
    ids: number[],
  ): Promise<KnowledgeDocument> {
    await guard()
    const target = requireDocument(docId)
    target.knowledgePoints = filterKnowledgePointsByIds(ids)
    target.updateTime = isoTime(0)
    return clone(target)
  },

  async reparseDocument(docId: number): Promise<KnowledgeDocument> {
    await guard()
    const target = requireDocument(docId)
    target.status = 'PARSING'
    target.chunkCount = 0
    target.errorMsg = null
    target.updateTime = isoTime(0)
    chunks[docId] = []
    return clone(target)
  },

  async publishDocument(docId: number): Promise<KnowledgeDocument> {
    await guard()
    const target = requireDocument(docId)
    if (!target.knowledgePoints.length) {
      throw new ApiError({
        message: '未绑定知识点的文档不能发布，请先绑定主知识点',
        code: 10000,
        httpStatus: 400,
      })
    }
    if (target.status !== 'READY') {
      throw new ApiError({ message: '文档尚未就绪（READY），不能发布', code: 10000, httpStatus: 400 })
    }
    target.publishStatus = 'PUBLISHED'
    target.updateTime = isoTime(0)
    recalcKnowledgeBase(target.kbId)
    return clone(target)
  },

  async unpublishDocument(docId: number): Promise<KnowledgeDocument> {
    await guard()
    const target = requireDocument(docId)
    target.publishStatus = 'DRAFT'
    target.updateTime = isoTime(0)
    recalcKnowledgeBase(target.kbId)
    return clone(target)
  },

  async removeDocument(docId: number): Promise<null> {
    await guard()
    const target = requireDocument(docId)
    documents = documents.filter((item) => item.id !== docId)
    delete chunks[docId]
    recalcKnowledgeBase(target.kbId)
    return null
  },

  async listChunks(docId: number): Promise<PageData<DocumentChunk>> {
    await guard()
    return {
      list: clone(chunks[docId] ?? []),
      total: (chunks[docId] ?? []).length,
      page_num: 1,
      page_size: (chunks[docId] ?? []).length || 1,
    }
  },

  async updateChunk(docId: number, chunkId: number, payload: Partial<DocumentChunk>): Promise<DocumentChunk> {
    await guard()
    const list = chunks[docId] ?? []
    const found = list.find((item) => item.id === chunkId)
    if (!found) throw new ApiError({ message: '切片不存在', code: 404, httpStatus: 404 })
    Object.assign(found, payload)
    return clone(found)
  },

  async listKnowledgePoints(query: KnowledgePointQuery): Promise<KnowledgePoint[]> {
    await guard()
    if (scenario() === 'empty') return []
    const filtered = query.subject
      ? knowledgePoints.filter((item) => item.subject === query.subject)
      : knowledgePoints
    return query.tree === false
      ? clone(filtered)
      : clone(buildKnowledgePointTree(filtered))
  },

  async createKnowledgePoint(payload: CreateKnowledgePointPayload): Promise<KnowledgePoint> {
    await guard()
    if (!/^KP_MATH1_(CALC|LINALG|PROB)_\d{3}$/.test(payload.code)) {
      throw new ApiError({
        message: '知识点 ID 必须符合 KP_MATH1_<模块>_<3 位数字>',
        code: 10000,
        httpStatus: 400,
      })
    }
    if (knowledgePoints.some((item) => item.code === payload.code)) {
      throw new ApiError({ message: '知识点 ID 已存在', code: 10000, httpStatus: 400 })
    }
    const created: KnowledgePoint = {
      id: Math.max(0, ...knowledgePoints.map((item) => item.id)) + 1,
      code: payload.code,
      subject: payload.subject,
      parentId: payload.parentId,
      name: payload.name,
      aliases: payload.aliases,
      description: payload.description,
      difficulty: payload.difficulty,
      sort: payload.sort,
      status: 1,
      version: 0,
      documentCount: 0,
      questionCount: 0,
    }
    knowledgePoints = [...knowledgePoints, created]
    return clone(created)
  },

  async updateKnowledgePoint(id: number, payload: Partial<KnowledgePoint>): Promise<KnowledgePoint> {
    await guard()
    const found = knowledgePoints.find((item) => item.id === id)
    if (!found) throw new ApiError({ message: '知识点不存在', code: 404, httpStatus: 404 })
    Object.assign(found, payload, { id, code: found.code, version: found.version + 1 })
    return clone(found)
  },

  async importKnowledgePoints(text: string): Promise<ImportResult> {
    await guard()
    const lines = text.split(/\r?\n/).filter((line) => line.trim() && !line.trim().startsWith('#'))
    const failures: ImportResult['failures'] = []
    let successCount = 0
    lines.forEach((line, index) => {
      const [code, name] = line.split(',').map((part) => part.trim())
      if (!/^KP_MATH1_(CALC|LINALG|PROB)_\d{3}$/.test(code ?? '') || !name) {
        failures.push({ line: index + 1, reason: '知识点 ID 或名称不符合格式' })
        return
      }
      successCount += 1
    })
    return { successCount, skippedCount: 0, failedCount: failures.length, failures }
  },

  async listQuestions(query: QuestionQuery): Promise<PageData<Question>> {
    await guard()
    if (scenario() === 'empty') {
      return { list: [], total: 0, page_num: query.page_num, page_size: query.page_size }
    }
    let filtered = [...questions]
    if (query.keyword?.trim()) {
      const keyword = query.keyword.trim()
      filtered = filtered.filter(
        (item) => item.stem.includes(keyword) || item.questionCode.includes(keyword),
      )
    }
    if (query.type) filtered = filtered.filter((item) => item.type === query.type)
    if (query.difficulty) filtered = filtered.filter((item) => item.difficulty === query.difficulty)
    if (query.reviewStatus) filtered = filtered.filter((item) => item.reviewStatus === query.reviewStatus)
    if (query.publishStatus) filtered = filtered.filter((item) => item.publishStatus === query.publishStatus)
    if (typeof query.knowledgePointId === 'number') {
      filtered = filtered.filter((item) =>
        item.knowledgePoints.some((pointRef) => pointRef.id === query.knowledgePointId),
      )
    }
    return pageOf(filtered, query.page_num, query.page_size)
  },

  async getQuestion(id: number): Promise<Question> {
    await guard()
    return clone(requireQuestion(id))
  },

  async createQuestion(payload: CreateQuestionPayload): Promise<Question> {
    await guard()
    const created: Question = {
      id: Math.max(0, ...questions.map((item) => item.id)) + 1,
      ...payload,
      explanation: payload.explanation || null,
      reviewStatus: 'DRAFT',
      publishStatus: 'DRAFT',
      version: 0,
      updateTime: isoTime(0),
    }
    questions = [created, ...questions]
    return clone(created)
  },

  async updateQuestion(id: number, payload: Partial<CreateQuestionPayload>): Promise<Question> {
    await guard()
    const target = requireQuestion(id)
    Object.assign(target, payload, { version: target.version + 1, updateTime: isoTime(0) })
    return clone(target)
  },

  async importQuestions(text: string): Promise<ImportResult> {
    await guard()
    const lines = text.split(/\r?\n/).filter((line) => line.trim() && !line.trim().startsWith('#'))
    const failures: ImportResult['failures'] = []
    let successCount = 0
    lines.forEach((line, index) => {
      if (!line.includes('|')) {
        failures.push({ line: index + 1, reason: '缺少字段分隔符，无法解析' })
        return
      }
      const pointCode = line.split('|')[2]?.trim() ?? ''
      if (pointCode && !knowledgePoints.some((item) => item.code === pointCode)) {
        failures.push({ line: index + 1, reason: '知识点 ID 不存在' })
        return
      }
      successCount += 1
    })
    return { successCount, skippedCount: 0, failedCount: failures.length, failures }
  },

  async approveQuestion(id: number): Promise<Question> {
    await guard()
    const target = requireQuestion(id)
    target.reviewStatus = 'APPROVED'
    target.updateTime = isoTime(0)
    return clone(target)
  },

  async publishQuestion(id: number): Promise<Question> {
    await guard()
    const target = requireQuestion(id)
    if (target.reviewStatus !== 'APPROVED') {
      throw new ApiError({ message: '题目未通过审核，不能发布', code: 10000, httpStatus: 400 })
    }
    target.publishStatus = 'PUBLISHED'
    target.updateTime = isoTime(0)
    return clone(target)
  },

  async removeQuestion(id: number): Promise<null> {
    await guard()
    questions = questions.filter((item) => item.id !== id)
    return null
  },

  async rebuildVectors(kbId: number): Promise<null> {
    await guard()
    documents
      .filter((item) => item.kbId === kbId)
      .forEach((item) => {
        if (item.status === 'FAILED') {
          item.status = 'EMBEDDING'
          item.errorMsg = null
        }
      })
    return null
  },

  async retrievalTest(kbId: number, payload: RetrievalTestPayload): Promise<{ items: RetrievalTestItem[] }> {
    await guard()
    if (scenario() === 'zero-hit' || !payload.query.trim()) return { items: [] }
    const limit = Math.max(1, Math.min(payload.topK || 5, retrievalSeeds.length))
    const filtered = payload.knowledgePointIds.length
      ? retrievalSeeds.filter(
          (item): item is RetrievalTestItem & { knowledgePointId: number } =>
            item.knowledgePointId !== null && payload.knowledgePointIds.includes(item.knowledgePointId),
        )
      : retrievalSeeds
    void kbId
    return { items: clone(filtered.slice(0, limit)) }
  },

  /** 知识点平铺视图：题目标签、文档绑定都靠它把 ID 翻成名称 */
  async listKnowledgePointOptions(): Promise<KnowledgePoint[]> {
    await guard()
    return clone(flattenTree(buildKnowledgePointTree(knowledgePoints)))
  },
}
