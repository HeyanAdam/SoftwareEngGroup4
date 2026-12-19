/**
 * 知识库管理后台用例（成员 C 文档 §19）
 *
 * 覆盖：路由与权限、上传校验、轮询生命周期、知识点树与覆盖状态、
 * 题库推荐规则、Mock 场景（403 / 500 / 零命中 / 空态）、发布门禁。
 */
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { routes } from '../../../app/router'
import { createMemoryHistory, createRouter } from 'vue-router'
import { registerDynamicMenuRoutes } from '../../../app/router/dynamicRoutes'
import { decideAccess } from '../../../app/router/access'
import { ApiError } from '../../../shared/api/request'
import {
  MOCK_SCENARIO_STORAGE_KEY,
  knowledgeAdminMock,
  setMockDelay,
} from '../knowledge/api/knowledgeAdmin.mock'
import {
  KNOWLEDGE_ADMIN_MOCK,
  KNOWLEDGE_ADMIN_PATHS,
  normalizeImportResult,
  normalizePage,
} from '../knowledge/api/knowledgeAdmin.api'
import {
  filterDocuments,
  filterKnowledgeBases,
  filterQuestions,
  hasDocumentLocalFilters,
} from '../knowledge/lib/filters'
import {
  createPollController,
  needsPolling,
  pickProcessingDocuments,
  POLL_INTERVAL_MS,
} from '../knowledge/lib/polling'
import {
  validateUploadSelection,
  MAX_FILE_SIZE,
} from '../knowledge/lib/uploadRules'
import { buildKnowledgePointTree, flattenTree, isValidKnowledgePointCode } from '../knowledge/lib/tree'
import { resolveCoverage, formatFileSize, formatTime } from '../knowledge/lib/status'
import { canRecommend, validateQuestionDraft, summarizeStem } from '../knowledge/lib/questionRules'
import type { KnowledgeDocument, KnowledgePoint, UploadDocumentMeta } from '../knowledge/types'

beforeAll(() => {
  setMockDelay(0)
})

beforeEach(() => {
  localStorage.setItem(MOCK_SCENARIO_STORAGE_KEY, 'normal')
})

afterEach(() => {
  localStorage.removeItem(MOCK_SCENARIO_STORAGE_KEY)
  vi.useRealTimers()
})

describe('路由与权限', () => {
  it('后台存在 /admin/knowledge 路由，权限码为 kb:view', () => {
    const router = createRouter({ history: createMemoryHistory(), routes })
    registerDynamicMenuRoutes(router, 'ADMIN', 'knowledge-admin-test-token', [{
      id: 1,
      parentId: null,
      menuKey: 'admin-knowledge',
      title: '知识库',
      path: '/admin/knowledge',
      component: 'admin-knowledge',
      icon: null,
      menuType: 'MENU',
      permissionCodes: 'kb:view',
      scope: 'ADMIN',
      sortNo: 1,
      children: [],
    }])
    const knowledge = router.resolve('/admin/knowledge')
    expect(knowledge.name).toBe('AdminKnowledge')
    expect(knowledge.meta.permission).toBe('kb:view')
  })

  it('内容运营（kb:view + doc:upload + admin:vector:manage）可进入，缺 kb:view 判 forbidden', () => {
    // 与后端 RoleConstants 的 CONTENT_OPERATOR 默认权限一致
    const allowed = decideAccess({
      scope: 'admin',
      token: 'admin-token',
      loaded: true,
      permissions: ['kb:view', 'kb:create', 'kb:delete', 'doc:upload', 'doc:delete', 'admin:vector:manage'],
      requiredPermission: 'kb:view',
    })
    expect(allowed.type).toBe('allow')

    const denied = decideAccess({
      scope: 'admin',
      token: 'admin-token',
      loaded: true,
      permissions: ['admin:user:list'],
      requiredPermission: 'kb:view',
    })
    expect(denied.type).toBe('forbidden')
    expect(denied).toMatchObject({ reason: 'permission' })
  })

  it('学生令牌进不了后台知识库（后台准入要求任意 admin:* 权限）', () => {
    const decision = decideAccess({
      scope: 'admin',
      token: 'student-token',
      loaded: true,
      permissions: ['chat:send', 'kb:view'],
      requiredPermission: 'kb:view',
    })
    expect(decision).toMatchObject({ type: 'forbidden', reason: 'scope' })
  })
})

describe('API 路径与分页收敛', () => {
  it('路径常量与契约 §11 一致', () => {
    expect(KNOWLEDGE_ADMIN_PATHS.bases).toBe('/knowledge-bases')
    expect(KNOWLEDGE_ADMIN_PATHS.documents(1)).toBe('/knowledge-bases/1/documents')
    expect(KNOWLEDGE_ADMIN_PATHS.chunks(12)).toBe('/knowledge-documents/12/chunks')
    expect(KNOWLEDGE_ADMIN_PATHS.rebuild(1)).toBe('/knowledge-bases/1/rebuild-vectors')
    expect(KNOWLEDGE_ADMIN_PATHS.retrievalTest(1)).toBe('/knowledge-bases/1/retrieval-test')
    expect(KNOWLEDGE_ADMIN_PATHS.publishQuestion(101)).toBe('/questions/101/publish')
  })

  it('数组与分页结构都收敛为 {list,total,page_num,page_size}', () => {
    expect(normalizePage([{ id: 1 }])).toMatchObject({ total: 1, page_num: 1 })
    expect(normalizePage(null)).toMatchObject({ list: [], total: 0 })
    expect(normalizePage({ list: [1, 2], total: 9, page_num: 2, page_size: 5 })).toMatchObject({
      total: 9,
      page_num: 2,
      page_size: 5,
    })
  })

  it('已切真实接口：Mock 开关关闭', () => {
    expect(KNOWLEDGE_ADMIN_MOCK).toBe(false)
  })

  it('ImportResult 只认后端的 created/updated/skipped/errors', () => {
    expect(
      normalizeImportResult({ created: 2, updated: 1, skipped: 0, errors: ['第 2 条缺少 code'] }),
    ).toEqual({ created: 2, updated: 1, skipped: 0, errors: ['第 2 条缺少 code'] })
    expect(normalizeImportResult(null)).toEqual({ created: 0, updated: 0, skipped: 0, errors: [] })
  })
})

describe('列表本地筛选（后端只给分页参数）', () => {
  const bases = [
    { id: 1, name: '数学一知识库', subject: '数学一', description: null, visibility: 1, docCount: 0 },
    { id: 2, name: '线性代数', subject: '数学一', description: null, visibility: 1, docCount: 0 },
  ]
  const doc = {
    id: 1,
    kbId: 1,
    originalFilename: '高数中值定理.md',
    fileExt: 'md',
    fileSize: 2048,
    subject: '数学一',
    docType: 'LECTURE' as const,
    knowledgePoints: [{ id: 7, code: 'KP_MATH1_CALC_007', name: '拉格朗日中值定理' }],
    chunkCount: 12,
    status: 'READY' as const,
    publishStatus: 'DRAFT' as const,
    errorMsg: null,
    createTime: '2026-11-28T15:00:00+08:00',
    updateTime: '2026-11-28T15:00:00+08:00',
    sourceName: '团队整理',
  }
  const question = {
    id: 1,
    questionCode: 'Q_MATH1_CALC_007_001',
    subject: '数学一',
    type: 'SINGLE_CHOICE' as const,
    difficulty: 'MEDIUM' as const,
    stem: '拉格朗日中值定理的条件是什么？',
    options: { A: '甲', B: '乙' },
    answer: 'A',
    explanation: null,
    knowledgePoints: [{ id: 7, relationType: 'PRIMARY' as const }],
    reviewStatus: 'APPROVED' as const,
    publishStatus: 'PUBLISHED' as const,
    version: 1,
  }

  it('知识库按名称/科目本地过滤', () => {
    expect(filterKnowledgeBases(bases, '').length).toBe(2)
    expect(filterKnowledgeBases(bases, '线性').map((item) => item.id)).toEqual([2])
    expect(filterKnowledgeBases(bases, '不存在')).toEqual([])
  })

  it('文档按关键词/状态/知识点/类型本地过滤，空条件不算本地筛选', () => {
    const empty = {
      keyword: '',
      status: '' as const,
      publishStatus: '' as const,
      knowledgePointId: '' as const,
      docType: '' as const,
      page_num: 1,
      page_size: 10,
    }
    expect(hasDocumentLocalFilters(empty)).toBe(false)
    expect(filterDocuments([doc], empty)).toHaveLength(1)
    expect(hasDocumentLocalFilters({ ...empty, keyword: '中值' })).toBe(true)
    expect(filterDocuments([doc], { ...empty, status: 'READY' })).toHaveLength(1)
    expect(filterDocuments([doc], { ...empty, status: 'FAILED' })).toHaveLength(0)
    expect(filterDocuments([doc], { ...empty, knowledgePointId: 7 })).toHaveLength(1)
    expect(filterDocuments([doc], { ...empty, knowledgePointId: 8 })).toHaveLength(0)
    expect(filterDocuments([doc], { ...empty, docType: 'TEXTBOOK' })).toHaveLength(0)
  })

  it('题目按关键词/知识点/题型/难度本地过滤', () => {
    const query = {
      keyword: '',
      knowledgePointId: '' as const,
      type: '' as const,
      difficulty: '' as const,
      reviewStatus: '' as const,
      publishStatus: '' as const,
      page_num: 1,
      page_size: 10,
    }
    expect(filterQuestions([question], query)).toHaveLength(1)
    expect(filterQuestions([question], { ...query, keyword: '中值' })).toHaveLength(1)
    expect(filterQuestions([question], { ...query, type: 'PROOF' })).toHaveLength(0)
    expect(filterQuestions([question], { ...query, difficulty: 'EASY' })).toHaveLength(0)
    expect(filterQuestions([question], { ...query, knowledgePointId: 7 })).toHaveLength(1)
  })
})

describe('上传校验', () => {
  const validSelection = {
    files: [{ name: '高数中值定理.md', size: 2048 }],
    knowledgePointIds: [7],
    sourceName: '2027 考研数学一考试大纲',
  }

  it('单文件合法时通过', () => {
    const result = validateUploadSelection(validSelection)
    expect(result.ok).toBe(true)
    expect(result.accepted).toHaveLength(1)
  })

  it('超大文件被剔除，其他文件继续提交', () => {
    const result = validateUploadSelection({
      ...validSelection,
      files: [
        { name: '正常.md', size: 2048 },
        { name: '超大.pdf', size: MAX_FILE_SIZE + 1 },
      ],
    })
    expect(result.accepted.map((file) => file.name)).toEqual(['正常.md'])
    expect(result.rejected[0]).toMatchObject({ name: '超大.pdf' })
  })

  it('未绑定知识点直接拦截', () => {
    const result = validateUploadSelection({ ...validSelection, knowledgePointIds: [] })
    expect(result.ok).toBe(false)
    expect(result.errors[0]).toContain('知识点')
  })

  it('不支持的类型被剔除、总量超限被拦截', () => {
    const wrongType = validateUploadSelection({
      ...validSelection,
      files: [{ name: '扫描件.exe', size: 1024 }],
    })
    expect(wrongType.accepted).toHaveLength(0)
    expect(wrongType.rejected[0]?.reason).toContain('不支持')

    const tooLarge = validateUploadSelection({
      ...validSelection,
      files: [
        { name: 'a.md', size: MAX_FILE_SIZE },
        { name: 'b.md', size: MAX_FILE_SIZE },
        { name: 'c.md', size: MAX_FILE_SIZE },
      ],
    })
    expect(tooLarge.errors.some((message) => message.includes('分批上传'))).toBe(true)
  })
})

describe('轮询生命周期', () => {
  const processing = { status: 'PARSING' as const }
  const ready = { status: 'READY' as const }

  it('只对处理中文档开启轮询', () => {
    expect(needsPolling([processing])).toBe(true)
    expect(needsPolling([ready, { status: 'FAILED' }])).toBe(false)
    expect(pickProcessingDocuments([
      { id: 1, status: 'PARSING' },
      { id: 2, status: 'READY' },
    ] as KnowledgeDocument[]).map((doc) => doc.id)).toEqual([1])
  })

  it('处理中启动、完成后停止，且前一次未返回不重复请求', async () => {
    vi.useFakeTimers()
    let pending = true
    let calls = 0
    const run = vi.fn(async () => {
      calls += 1
      if (pending) await new Promise((resolve) => setTimeout(resolve, 500))
    })

    const controller = createPollController({
      shouldContinue: () => calls < 2,
      run,
      isHidden: () => false,
    })

    controller.start()
    await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS)
    // 第一次请求还没结束，叠加一次手动 tick 不应再发
    await controller.tickNow()
    expect(calls).toBe(1)
    expect(controller.isRunning()).toBe(true)

    pending = false
    await vi.advanceTimersByTimeAsync(1000)
    await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS)
    expect(calls).toBe(2)
    controller.dispose()
    expect(controller.isRunning()).toBe(false)
  })

  it('页面隐藏时跳过请求，卸载后不再请求', async () => {
    vi.useFakeTimers()
    const run = vi.fn(async () => undefined)
    const controller = createPollController({
      shouldContinue: () => true,
      run,
      isHidden: () => true,
    })
    controller.start()
    await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS * 2)
    expect(run).not.toHaveBeenCalled()

    controller.dispose()
    await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS * 2)
    expect(run).not.toHaveBeenCalled()
  })
})

describe('知识点树与覆盖状态', () => {
  const list: KnowledgePoint[] = [
    {
      id: 1,
      code: 'KP_MATH1_CALC_001',
      subject: '数学一',
      parentId: null,
      name: '数学一',
      aliases: [],
      description: null,
      difficulty: 'MEDIUM',
      sort: 10,
      status: 1,
      version: 0,
    },
    {
      id: 2,
      code: 'KP_MATH1_CALC_002',
      subject: '数学一',
      parentId: 1,
      name: '高等数学',
      aliases: [],
      description: null,
      difficulty: 'MEDIUM',
      sort: 20,
      status: 1,
      version: 0,
    },
    {
      id: 3,
      code: 'KP_MATH1_CALC_003',
      subject: '数学一',
      parentId: 99,
      name: '孤儿节点',
      aliases: [],
      description: null,
      difficulty: 'MEDIUM',
      sort: 30,
      status: 1,
      version: 0,
    },
  ]

  it('平铺组装成树，父节点缺失时提升为根，且按 sort 排序', () => {
    const tree = buildKnowledgePointTree(list)
    expect(tree.map((node) => node.id)).toEqual([1, 3])
    expect(tree[0]?.children?.[0]?.id).toBe(2)
    expect(flattenTree(tree).map((node) => node.id)).toEqual([1, 2, 3])
  })

  it('稳定 ID 格式校验与覆盖状态', () => {
    expect(isValidKnowledgePointCode('KP_MATH1_CALC_007')).toBe(true)
    expect(isValidKnowledgePointCode('KP_MATH1_CALC_7')).toBe(false)
    expect(isValidKnowledgePointCode('kp_math1_calc_007')).toBe(false)

    expect(resolveCoverage(0, 0)).toBe('EMPTY')
    expect(resolveCoverage(2, 0)).toBe('DOC_ONLY')
    expect(resolveCoverage(2, 3)).toBe('COMPLETE')
    expect(resolveCoverage(undefined, 3)).toBeNull()
  })

  it('大小与时间格式化可读', () => {
    expect(formatFileSize(1024)).toBe('1.0 KB')
    expect(formatFileSize(1024 * 1024)).toBe('1.00 MB')
    expect(formatTime('2026-11-28T15:00:00+08:00')).toBe('2026-11-28 15:00')
    expect(formatTime(null)).toBe('—')
  })
})

describe('题库规则', () => {
  it('只有 APPROVED + PUBLISHED 可用于推荐', () => {
    expect(canRecommend({ reviewStatus: 'APPROVED', publishStatus: 'PUBLISHED' })).toBe(true)
    expect(canRecommend({ reviewStatus: 'APPROVED', publishStatus: 'DRAFT' })).toBe(false)
    expect(canRecommend({ reviewStatus: 'PENDING_REVIEW', publishStatus: 'PUBLISHED' })).toBe(false)
  })

  it('选择题必须有选项且答案落在选项内', () => {
    const base = {
      questionCode: 'Q_MATH1_CALC_007_001',
      stem: '题干',
      type: 'SINGLE_CHOICE' as const,
      options: { A: '甲', B: '乙' },
      knowledgePoints: [{ id: 7 }],
    }
    expect(validateQuestionDraft({ ...base, answer: 'C' })).toContain('不在选项范围内')
    expect(validateQuestionDraft({ ...base, answer: 'B' })).toBeNull()
    expect(validateQuestionDraft({ ...base, options: { A: '甲' }, answer: 'A' })).toContain('至少')
    expect(validateQuestionDraft({ ...base, answer: 'B', knowledgePoints: [] })).toContain('知识点')
  })

  it('题干摘要截断不影响长中文', () => {
    expect(summarizeStem('一二三四五六七八九十'.repeat(5)).endsWith('…')).toBe(true)
  })
})

describe('Mock 场景', () => {
  it('403 场景抛出无接口权限错误', async () => {
    localStorage.setItem(MOCK_SCENARIO_STORAGE_KEY, 'forbidden')
    await expect(knowledgeAdminMock.listKnowledgeBases({ page_num: 1, page_size: 10 })).rejects.toMatchObject({
      code: 10008,
      httpStatus: 403,
    })
  })

  it('500 场景抛出服务端异常，超时场景给出可读原因', async () => {
    localStorage.setItem(MOCK_SCENARIO_STORAGE_KEY, 'server-error')
    await expect(knowledgeAdminMock.listDocuments(1, { page_num: 1, page_size: 10 })).rejects.toBeInstanceOf(ApiError)

    localStorage.setItem(MOCK_SCENARIO_STORAGE_KEY, 'timeout')
    await expect(
      knowledgeAdminMock.uploadDocument(1, { name: 'a.md', size: 10 }, {} as UploadDocumentMeta),
    ).rejects.toMatchObject({ message: expect.stringContaining('Embedding API 超时') })
  })

  it('空态场景返回空列表而不是报错', async () => {
    localStorage.setItem(MOCK_SCENARIO_STORAGE_KEY, 'empty')
    const page = await knowledgeAdminMock.listKnowledgeBases({ page_num: 1, page_size: 10 })
    expect(page.list).toEqual([])
    expect(page.total).toBe(0)
  })

  it('正常场景下知识库、六层树、多状态文档、20 道题齐备', async () => {
    const bases = await knowledgeAdminMock.listKnowledgeBases({ page_num: 1, page_size: 10 })
    expect(bases.list.length).toBeGreaterThanOrEqual(2)

    const tree = await knowledgeAdminMock.listKnowledgePoints({ subject: '数学一', tree: true })
    const depth = (nodes: typeof tree): number =>
      nodes.length ? 1 + Math.max(...nodes.map((node) => depth(node.children ?? []))) : 0
    expect(depth(tree)).toBeGreaterThanOrEqual(6)

    const docs = await knowledgeAdminMock.listDocuments(1, { page_num: 1, page_size: 50 })
    const statuses = new Set(docs.list.map((doc) => doc.status))
    expect(statuses.size).toBeGreaterThanOrEqual(4)
    expect(docs.list.filter((doc) => doc.status === 'FAILED').length).toBeGreaterThanOrEqual(3)
    expect(docs.list.some((doc) => doc.originalFilename.length > 60)).toBe(true)

    const questions = await knowledgeAdminMock.listQuestions({ page_num: 1, page_size: 50 })
    expect(questions.total).toBe(20)
  })
})

describe('发布门禁', () => {
  it('未绑定知识点的文档不能发布', async () => {
    const created = await knowledgeAdminMock.uploadDocument(
      1,
      { name: '无知识点.md', size: 1024 },
      {
        subject: '数学一',
        docType: 'KNOWLEDGE_CARD',
        knowledgePointIds: [],
        sourceName: '团队整理',
        sourceUrl: '',
        authority: 'TEAM_REVIEWED',
        examYear: 2027,
      },
    )
    expect(created.knowledgePoints).toEqual([])
    await expect(knowledgeAdminMock.publishDocument(created.id)).rejects.toMatchObject({
      message: expect.stringContaining('知识点'),
    })
  })

  it('题目未审核通过不能发布；审核通过后可发布并进入可推荐状态', async () => {
    const page = await knowledgeAdminMock.listQuestions({ page_num: 1, page_size: 50 })
    const pending = page.list.find((item) => item.reviewStatus !== 'APPROVED')
    expect(pending).toBeTruthy()
    if (!pending) return

    await expect(knowledgeAdminMock.publishQuestion(pending.id)).rejects.toMatchObject({
      message: expect.stringContaining('审核'),
    })
    const approved = await knowledgeAdminMock.approveQuestion(pending.id)
    const published = await knowledgeAdminMock.publishQuestion(approved.id)
    expect(canRecommend(published)).toBe(true)
  })

  it('零命中与正常命中必须区分', async () => {
    localStorage.setItem(MOCK_SCENARIO_STORAGE_KEY, 'zero-hit')
    const zero = await knowledgeAdminMock.retrievalTest(1, {
      query: '高数中值定理怎么用',
      topK: 5,
      subject: '数学一',
      knowledgePointIds: [],
    })
    expect(zero.items).toEqual([])

    localStorage.setItem(MOCK_SCENARIO_STORAGE_KEY, 'normal')
    const hit = await knowledgeAdminMock.retrievalTest(1, {
      query: '高数中值定理怎么用',
      topK: 5,
      subject: '数学一',
      knowledgePointIds: [],
    })
    expect(hit.items.length).toBeGreaterThanOrEqual(5)
    expect(hit.items[0]).toMatchObject({ knowledgePointName: expect.any(String), documentId: expect.any(Number) })
  })
})

describe('上传接口字段', () => {
  it('上传提交后文档进入 UPLOADED / DRAFT 并绑定知识点', async () => {
    const file = new File(['内容'], '高数中值定理.md', { type: 'text/markdown' })
    const progress: number[] = []
    const created = await knowledgeAdminMock.uploadDocument(
      1,
      { name: file.name, size: file.size },
      {
        subject: '数学一',
        docType: 'KNOWLEDGE_CARD',
        knowledgePointIds: [5],
        sourceName: '团队整理',
        sourceUrl: '',
        authority: 'TEAM_REVIEWED',
        examYear: 2027,
      },
      (percent) => progress.push(percent),
    )
    expect(created.status).toBe('UPLOADED')
    expect(created.publishStatus).toBe('DRAFT')
    expect(created.knowledgePoints[0]?.id).toBe(5)
    expect(progress.at(-1)).toBe(100)
  })
})
