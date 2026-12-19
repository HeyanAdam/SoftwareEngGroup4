// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import ReportPage from '../ReportPage.vue'
import type { KnowledgeStateItem } from '../types'
import type { TodayOverview } from '../../today/types'

const mocks = vi.hoisted(() => ({
  allowed: new Set<string>(),
  push: vi.fn(),
  fetchKnowledgeStates: vi.fn(),
  fetchWeeklyReport: vi.fn(),
  generateTodayPlan: vi.fn(),
  fetchTodayOverview: vi.fn(),
  getMajorTrend: vi.fn(),
  listMockPapers: vi.fn(),
  fetchInterviewSessionPage: vi.fn(),
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: mocks.push }),
}))

vi.mock('../../../shared/utils/permission', () => ({
  usePermission: () => ({
    hasPermission: (code: string) => mocks.allowed.has(code),
    hasAnyPermission: (codes: readonly string[]) => codes.some((code) => mocks.allowed.has(code)),
    hasRole: () => false,
  }),
}))

vi.mock('../api/knowledgeState.api', () => ({
  fetchKnowledgeStates: (...args: unknown[]) => mocks.fetchKnowledgeStates(...args),
  REPORT_PATHS: { knowledgeStates: '/knowledge-states' },
}))

vi.mock('../../studyplan/api/studyplan.api', () => ({
  fetchWeeklyReport: (...args: unknown[]) => mocks.fetchWeeklyReport(...args),
  generateTodayPlan: (...args: unknown[]) => mocks.generateTodayPlan(...args),
}))

vi.mock('../../today/api/today.api', () => ({
  fetchTodayOverview: (...args: unknown[]) => mocks.fetchTodayOverview(...args),
}))

vi.mock('../../school/api/school.api', () => ({
  getMajorTrend: (...args: unknown[]) => mocks.getMajorTrend(...args),
}))

vi.mock('../../mockexam/api/mockExam.api', () => ({
  listMockPapers: (...args: unknown[]) => mocks.listMockPapers(...args),
}))

vi.mock('../../interview/api', () => ({
  fetchInterviewSessionPage: (...args: unknown[]) => mocks.fetchInterviewSessionPage(...args),
}))

function knowledgeItem(overrides: Partial<KnowledgeStateItem> = {}): KnowledgeStateItem {
  return {
    knowledgePointId: 1024,
    name: '拉格朗日中值定理',
    subject: '数学',
    masteryScore: 0.45,
    weaknessLabel: '薄弱',
    wrongCount7d: 2,
    questionCount7d: 4,
    lastEventAt: null,
    deepLink: { type: 'KNOWLEDGE_POINT', id: 1024, path: '/learn/qa?kp=1024' },
    ...overrides,
  }
}

function overviewWithTargetSchool(schoolMajorId: number | null): TodayOverview {
  return {
    serverTime: '2026-12-18T10:00:00+08:00',
    user: {
      userId: 1,
      nickname: 'student_demo',
      targetSchool:
        schoolMajorId === null
          ? null
          : {
              schoolMajorId,
              schoolName: '示例大学',
              majorName: '计算机技术',
              examSubjects: '101|201|301|408',
            },
    },
    countdown: null,
    persona: null,
    todayPlan: null,
    weakKnowledgePoints: [],
    reviewQuestions: [],
    recommendations: [],
    recentChat: null,
    notices: [],
    badges: { unreadNotifications: 0, dueToday: 0, overdue: 0 },
    degraded: [],
  }
}

function emptyWeekly(): Record<string, unknown> {
  return { reportId: null }
}

function mountPage() {
  return mount(ReportPage, {
    global: {
      plugins: [ElementPlus],
      stubs: { MasteryRadarChart: true, TrendChart: true },
    },
  })
}

beforeEach(() => {
  mocks.allowed.clear()
  mocks.push.mockReset()
  mocks.fetchKnowledgeStates.mockReset().mockResolvedValue({ items: [], total: 0 })
  mocks.fetchWeeklyReport.mockReset().mockResolvedValue(emptyWeekly())
  mocks.generateTodayPlan.mockReset().mockResolvedValue({})
  mocks.fetchTodayOverview.mockReset().mockResolvedValue(overviewWithTargetSchool(null))
  mocks.getMajorTrend.mockReset().mockResolvedValue([])
  mocks.listMockPapers.mockReset().mockResolvedValue({ items: [], total: 0 })
  mocks.fetchInterviewSessionPage.mockReset().mockResolvedValue({ items: [], total: 0 })
})

describe('ReportPage 报告页', () => {
  it('无权限时隐藏院校趋势/最近模考/最近复试与生成按钮，且不请求对应接口', async () => {
    mocks.fetchKnowledgeStates.mockResolvedValue({ items: [knowledgeItem()], total: 1 })
    const wrapper = mountPage()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('学情雷达')
    expect(text).toContain('拉格朗日中值定理')
    expect(text).not.toContain('院校趋势')
    expect(text).not.toContain('最近模考')
    expect(text).not.toContain('最近复试')
    expect(text).not.toContain('生成明日任务')

    expect(mocks.fetchTodayOverview).not.toHaveBeenCalled()
    expect(mocks.getMajorTrend).not.toHaveBeenCalled()
    expect(mocks.listMockPapers).not.toHaveBeenCalled()
    expect(mocks.fetchInterviewSessionPage).not.toHaveBeenCalled()
    expect(mocks.generateTodayPlan).not.toHaveBeenCalled()

    // 掌握度点击走 deepLink 白名单出口
    await wrapper.find('[data-test="report-mastery-row"]').trigger('click')
    expect(mocks.push).toHaveBeenCalledWith('/learn/qa?kp=1024')
  })

  it('区块失败隔离：模考/周报失败不影响掌握度与复试展示', async () => {
    mocks.allowed.add('school:view')
    mocks.allowed.add('mock:view')
    mocks.allowed.add('interview:view')
    mocks.fetchKnowledgeStates.mockResolvedValue({ items: [knowledgeItem()], total: 1 })
    mocks.fetchWeeklyReport.mockRejectedValue(new Error('周报服务不可用'))
    mocks.listMockPapers.mockRejectedValue(new Error('模考服务不可用'))
    mocks.fetchInterviewSessionPage.mockResolvedValue({
      items: [
        {
          id: 88,
          questionId: 7,
          questionContent: '请介绍你的毕业设计',
          status: 'FINISHED',
          submittedAt: '2026-12-18T09:30:00+08:00',
          createTime: '2026-12-18T09:00:00+08:00',
        },
      ],
      total: 1,
    })

    const wrapper = mountPage()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('拉格朗日中值定理')
    expect(text).toContain('请介绍你的毕业设计')
    expect(text).toContain('模考服务不可用')
    expect(text).toContain('周报服务不可用')
    // 无目标院校时不画空图，直接给下一步说明
    expect(text).toContain('尚未设置目标院校')
    expect(mocks.getMajorTrend).not.toHaveBeenCalled()

    await wrapper.find('[data-test="report-interview-row"]').trigger('click')
    expect(mocks.push).toHaveBeenCalledWith({
      name: 'PracticeInterviewSession',
      params: { sessionId: 88 },
    })
  })

  it('院校趋势与最近模考：展示真实数据，模考只列已提交/已判分并跳报告', async () => {
    mocks.allowed.add('school:view')
    mocks.allowed.add('mock:view')
    mocks.fetchTodayOverview.mockResolvedValue(overviewWithTargetSchool(302))
    mocks.getMajorTrend.mockResolvedValue([
      { year: 2024, retestLine: 320, nationalLine: 273, admitCount: 50, applicants: 300, ratio: 6 },
    ])
    mocks.listMockPapers.mockResolvedValue({
      items: [
        {
          paperId: 7,
          title: '数学冲刺卷',
          subject: '数学',
          questionCount: 10,
          totalScore: 100,
          status: 'SCORED',
          score: 88,
          correctCount: 9,
          startedAt: null,
          submittedAt: '2026-12-18T10:00:00+08:00',
          createTime: '2026-12-18T09:00:00+08:00',
        },
        {
          paperId: 8,
          title: '未完成的草稿卷',
          subject: '数学',
          questionCount: 10,
          totalScore: 100,
          status: 'CREATED',
          score: null,
          correctCount: null,
          startedAt: null,
          submittedAt: null,
          createTime: '2026-12-18T09:00:00+08:00',
        },
      ],
      total: 2,
    })

    const wrapper = mountPage()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('示例大学 · 计算机技术')
    expect(text).toContain('数学冲刺卷')
    expect(text).not.toContain('未完成的草稿卷')

    const mockRows = wrapper.findAll('[data-test="report-mock-row"]')
    expect(mockRows).toHaveLength(1)
    await mockRows[0].trigger('click')
    expect(mocks.push).toHaveBeenCalledWith({
      name: 'PracticeMockReport',
      params: { paperId: 7 },
    })
  })

  it('生成明日任务：请求中重复点击不重复调用，成功后刷新报告数据', async () => {
    mocks.allowed.add('study-plan:create')
    let resolveGenerate!: (value: unknown) => void
    mocks.generateTodayPlan.mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveGenerate = resolve
        }),
    )

    const wrapper = mountPage()
    await flushPromises()
    expect(mocks.fetchKnowledgeStates).toHaveBeenCalledTimes(1)
    expect(mocks.fetchWeeklyReport).toHaveBeenCalledTimes(1)

    const button = wrapper.find('[data-test="report-generate-plan"]')
    expect(button.exists()).toBe(true)
    await button.trigger('click')
    await button.trigger('click')
    expect(mocks.generateTodayPlan).toHaveBeenCalledTimes(1)

    resolveGenerate({})
    await flushPromises()
    expect(mocks.fetchKnowledgeStates).toHaveBeenCalledTimes(2)
    expect(mocks.fetchWeeklyReport).toHaveBeenCalledTimes(2)
  })
})
