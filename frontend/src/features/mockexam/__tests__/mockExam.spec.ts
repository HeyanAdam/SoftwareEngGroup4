import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { defineComponent, h, nextTick } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppAsyncState from '../../../shared/components/AppAsyncState.vue'
import MockExamHomePage from '../MockExamHomePage.vue'
import MockExamReportPage from '../MockExamReportPage.vue'
import MockExamTakingPage from '../MockExamTakingPage.vue'
import { QUESTION_COUNT_OPTIONS, MOCK_SUBJECTS, type PaperDetail, type PaperListItem } from '../types'
import {
  createMockPaper,
  getMockPaper,
  listMockPapers,
  submitMockPaper,
} from '../api/mockExam.api'
import { fetchPracticeBanks } from '../../practice/api/practice.api'

const routerMock = vi.hoisted(() => ({
  push: vi.fn(() => Promise.resolve()),
  replace: vi.fn(() => Promise.resolve()),
}))

vi.mock('vue-router', () => ({
  useRouter: () => routerMock,
  useRoute: () => ({ params: { paperId: '500' } }),
  onBeforeRouteLeave: () => undefined,
}))

vi.mock('../api/mockExam.api', () => ({
  listMockPapers: vi.fn(),
  getMockPaper: vi.fn(),
  createMockPaper: vi.fn(),
  submitMockPaper: vi.fn(),
  MOCK_EXAM_PATHS: {
    list: '/mock-papers',
    detail: (paperId: number) => `/mock-papers/${paperId}`,
    submit: (paperId: number) => `/mock-papers/${paperId}/submit`,
  },
}))

vi.mock('../../practice/api/practice.api', () => ({
  fetchPracticeBanks: vi.fn(),
}))

vi.mock('element-plus', () => ({
  ElMessage: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
  ElMessageBox: { confirm: vi.fn() },
}))

/** el-button 换成真实 button，才能触发页面上的点击逻辑 */
const ButtonStub = defineComponent({
  name: 'ElButtonStub',
  emits: ['click'],
  setup(_props, { slots, emit }) {
    return () => h('button', { class: 'stub-btn', onClick: () => emit('click') }, slots.default?.())
  },
})

const mountOptions = {
  global: {
    components: { 'el-button': ButtonStub },
    stubs: {
      'el-select': true,
      'el-option': true,
      'el-input': true,
      'el-pagination': true,
      'el-alert': true,
      'el-tag': true,
      'el-skeleton': true,
      'el-radio-group': true,
      'el-radio': true,
      'el-checkbox-group': true,
      'el-checkbox': true,
    },
  },
}

function buttonByText(wrapper: VueWrapper, text: string) {
  const target = wrapper.findAll('.stub-btn').find((btn) => btn.text().includes(text))
  if (!target) {
    throw new Error(`未找到文案为「${text}」的按钮`)
  }
  return target
}

function makeListItem(overrides: Partial<PaperListItem> = {}): PaperListItem {
  return {
    paperId: 500,
    title: '专业课模拟卷（第 1 套）',
    subject: '专业课',
    questionCount: 5,
    totalScore: 100,
    status: 'ANSWERING',
    score: null,
    correctCount: null,
    startedAt: '2026-12-18T09:30:00+08:00',
    submittedAt: null,
    createTime: '2026-12-18T09:30:00+08:00',
    ...overrides,
  }
}

function makeDetail(overrides: Partial<PaperDetail> = {}): PaperDetail {
  return {
    paperId: 500,
    title: '专业课模拟卷（第 1 套）',
    subject: '专业课',
    questionCount: 5,
    totalScore: 100,
    status: 'ANSWERING',
    score: null,
    correctCount: null,
    startedAt: '2026-12-18T09:30:00+08:00',
    submittedAt: null,
    questions: [1, 2, 3, 4, 5].map((seq) => ({
      seq,
      questionId: 1000 + seq,
      type: 'SINGLE_CHOICE' as const,
      stem: `第 ${seq} 题：数据结构基础`,
      options: { A: '选项 A', B: '选项 B', C: '选项 C', D: '选项 D' },
      score: 20,
      userAnswer: null,
      correct: null,
      answer: null,
      explanation: null,
      knowledgePoints: null,
    })),
    report: null,
    ...overrides,
  }
}

beforeEach(() => {
  routerMock.push.mockClear()
  routerMock.replace.mockClear()
  vi.mocked(ElMessageBox.confirm).mockResolvedValue('confirm' as never)
  vi.mocked(fetchPracticeBanks).mockResolvedValue([
    {
      subject: '数学一',
      label: '数学一',
      total: 60,
      answered: 0,
      nextQuestionId: 1,
      completed: false,
    },
    {
      subject: 'CS408',
      label: '408',
      total: 200,
      answered: 0,
      nextQuestionId: 61,
      completed: false,
    },
  ])
})

describe('模考常量', () => {
  it('组卷学科与正式题库一致，题量档位与后端 5~10 一致', () => {
    expect(MOCK_SUBJECTS).toEqual(['数学一', 'CS408'])
    expect(QUESTION_COUNT_OPTIONS[0]).toBe(5)
    expect(QUESTION_COUNT_OPTIONS[QUESTION_COUNT_OPTIONS.length - 1]).toBe(10)
  })
})

describe('模考列表页', () => {
  it('加载成功后渲染试卷与总场次', async () => {
    vi.mocked(listMockPapers).mockResolvedValue({ items: [makeListItem()], total: 1 })
    const wrapper = mount(MockExamHomePage, mountOptions)
    await flushPromises()

    expect(listMockPapers).toHaveBeenCalledWith(1, 20)
    expect(wrapper.text()).toContain('共 1 场模考')
    expect(wrapper.text()).toContain('专业课模拟卷（第 1 套）')
    expect(wrapper.text()).toContain('答题中')
  })

  it('空列表走空状态，不当成错误', async () => {
    vi.mocked(listMockPapers).mockResolvedValue({ items: [], total: 0 })
    const wrapper = mount(MockExamHomePage, mountOptions)
    await flushPromises()

    expect(wrapper.text()).toContain('还没有模考记录')
  })

  it('加载失败显示错误态，重试会再请求一次', async () => {
    vi.mocked(listMockPapers).mockRejectedValueOnce(new Error('网络异常'))
    const wrapper = mount(MockExamHomePage, mountOptions)
    await flushPromises()
    expect(wrapper.text()).toContain('网络异常')

    vi.mocked(listMockPapers).mockResolvedValue({ items: [makeListItem()], total: 1 })
    wrapper.findComponent(AppAsyncState).vm.$emit('retry')
    await flushPromises()

    expect(listMockPapers).toHaveBeenCalledTimes(2)
    expect(wrapper.text()).toContain('专业课模拟卷（第 1 套）')
  })

  it('生成成功后带 paperId 进入答题页', async () => {
    vi.mocked(listMockPapers).mockResolvedValue({ items: [], total: 0 })
    vi.mocked(createMockPaper).mockResolvedValue(makeDetail())
    const wrapper = mount(MockExamHomePage, mountOptions)
    await flushPromises()

    await buttonByText(wrapper, '生成并开始').trigger('click')
    await flushPromises()

    expect(createMockPaper).toHaveBeenCalledWith({ subject: '数学一', questionCount: 5 })
    expect(routerMock.push).toHaveBeenCalledWith('/practice/mock/500')
  })

  it('连点生成只发一次请求', async () => {
    vi.mocked(listMockPapers).mockResolvedValue({ items: [], total: 0 })
    vi.mocked(createMockPaper).mockResolvedValue(makeDetail())
    const wrapper = mount(MockExamHomePage, mountOptions)
    await flushPromises()

    const btn = buttonByText(wrapper, '生成并开始')
    await Promise.all([btn.trigger('click'), btn.trigger('click')])
    await flushPromises()

    expect(createMockPaper).toHaveBeenCalledTimes(1)
  })

  it('题库不足时展示后端错误文案，不跳转', async () => {
    vi.mocked(listMockPapers).mockResolvedValue({ items: [], total: 0 })
    vi.mocked(createMockPaper).mockRejectedValue(new Error('该学科可组卷题目不足'))
    const wrapper = mount(MockExamHomePage, mountOptions)
    await flushPromises()

    await buttonByText(wrapper, '生成并开始').trigger('click')
    await flushPromises()

    expect(ElMessage.error).toHaveBeenCalledWith('该学科可组卷题目不足')
    expect(routerMock.push).not.toHaveBeenCalled()
  })

  it('已判分的卷子按钮进报告页，未判分的进答题页', async () => {
    vi.mocked(listMockPapers).mockResolvedValue({
      items: [
        makeListItem({ paperId: 700, status: 'SCORED', score: 80, correctCount: 4 }),
        makeListItem({ paperId: 701 }),
      ],
      total: 2,
    })
    const wrapper = mount(MockExamHomePage, mountOptions)
    await flushPromises()

    await buttonByText(wrapper, '查看报告').trigger('click')
    await buttonByText(wrapper, '继续作答').trigger('click')

    expect(routerMock.push).toHaveBeenNthCalledWith(1, '/practice/mock/700/report')
    expect(routerMock.push).toHaveBeenNthCalledWith(2, '/practice/mock/701')
  })
})

describe('模考答题页', () => {
  it('加载后渲染题干，答案留空不伪造', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(makeDetail())
    const wrapper = mount(MockExamTakingPage, mountOptions)
    await flushPromises()

    expect(getMockPaper).toHaveBeenCalledWith(500)
    expect(wrapper.text()).toContain('第 1 题：数据结构基础')
    expect(wrapper.text()).toContain('已作答 0 题')
  })

  it('已判分的卷子直接跳报告页', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(makeDetail({ status: 'SCORED', score: 80 }))
    mount(MockExamTakingPage, mountOptions)
    await flushPromises()

    expect(routerMock.replace).toHaveBeenCalledWith('/practice/mock/500/report')
  })

  it('交卷时缺项按空字符串提交，成功后进报告页', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(makeDetail())
    vi.mocked(submitMockPaper).mockResolvedValue({
      paperId: 500,
      status: 'SCORED',
      score: 80,
      totalScore: 100,
      correctCount: 4,
      questionCount: 5,
    })
    const wrapper = mount(MockExamTakingPage, mountOptions)
    await flushPromises()

    await buttonByText(wrapper, '交卷').trigger('click')
    await flushPromises()

    expect(ElMessageBox.confirm).toHaveBeenCalledTimes(1)
    expect(vi.mocked(ElMessageBox.confirm).mock.calls[0][0]).toContain('还有 5 题未作答')
    expect(submitMockPaper).toHaveBeenCalledWith(500, [
      { questionId: 1001, answer: '' },
      { questionId: 1002, answer: '' },
      { questionId: 1003, answer: '' },
      { questionId: 1004, answer: '' },
      { questionId: 1005, answer: '' },
    ])
    expect(routerMock.replace).toHaveBeenCalledWith('/practice/mock/500/report')
  })

  it('确认框里取消交卷不发请求', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(makeDetail())
    vi.mocked(ElMessageBox.confirm).mockRejectedValue(new Error('cancel'))
    const wrapper = mount(MockExamTakingPage, mountOptions)
    await flushPromises()

    await buttonByText(wrapper, '交卷').trigger('click')
    await flushPromises()

    expect(submitMockPaper).not.toHaveBeenCalled()
    expect(routerMock.replace).not.toHaveBeenCalled()
  })

  it('交卷失败留在当前页并提示错误', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(makeDetail())
    vi.mocked(submitMockPaper).mockRejectedValue(new Error('试卷已被判分'))
    const wrapper = mount(MockExamTakingPage, mountOptions)
    await flushPromises()

    await buttonByText(wrapper, '交卷').trigger('click')
    await flushPromises()

    expect(ElMessage.error).toHaveBeenCalledWith('试卷已被判分')
    expect(routerMock.replace).not.toHaveBeenCalled()
  })

  it('连点交卷只确认一次、只提交一次', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(makeDetail())
    vi.mocked(submitMockPaper).mockResolvedValue({
      paperId: 500,
      status: 'SCORED',
      score: 80,
      totalScore: 100,
      correctCount: 4,
      questionCount: 5,
    })
    const wrapper = mount(MockExamTakingPage, mountOptions)
    await flushPromises()

    const btn = buttonByText(wrapper, '交卷')
    await btn.trigger('click')
    await btn.trigger('click')
    await nextTick()
    await flushPromises()

    expect(ElMessageBox.confirm).toHaveBeenCalledTimes(1)
    expect(submitMockPaper).toHaveBeenCalledTimes(1)
  })
})

describe('模考报告页', () => {
  it('已判分展示得分、薄弱知识点与逐题解析', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(
      makeDetail({
        status: 'SCORED',
        score: 80,
        correctCount: 4,
        submittedAt: '2026-12-18T09:50:00+08:00',
        report: {
          score: 80,
          totalScore: 100,
          correctCount: 4,
          questionCount: 5,
          weakKnowledgePoints: [
            {
              knowledgePointId: 7,
              name: '栈与队列',
              wrongCount: 1,
              totalCount: 2,
              deepLink: { type: 'KNOWLEDGE_POINT', id: 7, path: '/learn/qa?kp=7' },
            },
          ],
        },
      }),
    )
    const wrapper = mount(MockExamReportPage, mountOptions)
    await flushPromises()

    expect(wrapper.text()).toContain('80')
    expect(wrapper.text()).toContain('答对 4 / 5 题')
    expect(wrapper.text()).toContain('栈与队列')
    expect(wrapper.text()).toContain('错 1 / 2 题')
    expect(wrapper.text()).toContain('第 1 题：数据结构基础')
  })

  it('薄弱知识点「去复习」走 deepLink 白名单出口', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(
      makeDetail({
        status: 'SCORED',
        score: 80,
        correctCount: 4,
        report: {
          score: 80,
          totalScore: 100,
          correctCount: 4,
          questionCount: 5,
          weakKnowledgePoints: [
            {
              knowledgePointId: 7,
              name: '栈与队列',
              wrongCount: 1,
              totalCount: 2,
              deepLink: { type: 'KNOWLEDGE_POINT', id: 7, path: '/learn/qa?kp=7' },
            },
            {
              knowledgePointId: 8,
              name: '非法链接',
              wrongCount: 1,
              totalCount: 1,
              deepLink: { type: 'KNOWLEDGE_POINT', id: 8, path: 'https://evil.example.com' },
            },
          ],
        },
      }),
    )
    const wrapper = mount(MockExamReportPage, mountOptions)
    await flushPromises()

    const buttons = wrapper.findAll('.stub-btn').filter((btn) => btn.text().includes('去复习'))
    await buttons[0].trigger('click')
    await buttons[1].trigger('click')

    expect(routerMock.push).toHaveBeenNthCalledWith(1, '/learn/qa?kp=7')
    expect(routerMock.push).toHaveBeenNthCalledWith(2, '/today')
  })

  it('未交卷的卷子不给分数，引导去作答', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(makeDetail())
    const wrapper = mount(MockExamReportPage, mountOptions)
    await flushPromises()

    expect(wrapper.text()).toContain('未交卷')
    await buttonByText(wrapper, '去作答').trigger('click')
    expect(routerMock.push).toHaveBeenCalledWith('/practice/mock/500')
  })

  it('已判分可跳到错题本', async () => {
    vi.mocked(getMockPaper).mockResolvedValue(
      makeDetail({ status: 'SCORED', score: 80, correctCount: 4 }),
    )
    const wrapper = mount(MockExamReportPage, mountOptions)
    await flushPromises()

    await buttonByText(wrapper, '去错题本').trigger('click')
    expect(routerMock.push).toHaveBeenCalledWith('/practice/wrong')
  })

  it('接口失败显示错误态并可重试', async () => {
    vi.mocked(getMockPaper).mockRejectedValueOnce(new Error('报告不存在'))
    const wrapper = mount(MockExamReportPage, mountOptions)
    await flushPromises()
    expect(wrapper.text()).toContain('报告不存在')

    vi.mocked(getMockPaper).mockResolvedValue(
      makeDetail({ status: 'SCORED', score: 80, correctCount: 4 }),
    )
    wrapper.findComponent(AppAsyncState).vm.$emit('retry')
    await flushPromises()
    expect(wrapper.text()).toContain('答对 4 / 5 题')
  })
})
