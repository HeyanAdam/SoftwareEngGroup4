// @vitest-environment jsdom
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const {
  getWrongQuestionsMock,
  getWrongQuestionRecommendationsMock,
  markQuestionMasteredMock,
  pushMock,
} = vi.hoisted(() => ({
  getWrongQuestionsMock: vi.fn(),
  getWrongQuestionRecommendationsMock: vi.fn(),
  markQuestionMasteredMock: vi.fn(),
  pushMock: vi.fn(),
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: pushMock }),
}))

vi.mock('../api/wrongQuestion.api', () => ({
  getWrongQuestions: getWrongQuestionsMock,
  getWrongQuestionRecommendations: getWrongQuestionRecommendationsMock,
  markQuestionMastered: markQuestionMasteredMock,
}))

import WrongBookPage from '../WrongBookPage.vue'

describe('WrongBookPage', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    getWrongQuestionsMock.mockResolvedValue({
      total: 1,
      items: [
        {
          questionId: 101,
          stemPreview: '计算等比级数 ∑(n=1→∞) (1/2)^n 的和。',
          knowledgePointId: 1,
          difficulty: 'EASY',
          lastWrongAt: '2026-12-20T15:31:15+08:00',
          wrongCount: 1,
          deepLink: { type: 'QUESTION', id: 101, path: '/practice/101' },
        },
      ],
    })
    getWrongQuestionRecommendationsMock.mockResolvedValue({
      generatedAt: '2026-12-21T10:00:00+08:00',
      items: [{
        id: 901,
        scene: 'REALTIME_PROFILE',
        contextType: 'KNOWLEDGE_POINT',
        contextId: 1,
        type: 'QUESTION',
        title: '错题巩固：完成 1 道级数备选题',
        reason: '最近 30 分钟内答错 1 道题。',
        reasonTags: ['错题强化', '同题型备选'],
        actionType: 'CREATE_TASK',
        actionLabel: '加入今日计划',
        actionPath: null,
        score: 1.1,
        estimatedMinutes: 5,
        subject: '数学一',
        knowledgePoint: { id: 1, code: 'KP_MATH1_SERIES_001', name: '级数' },
        question: {
          id: 202,
          stemPreview: '判断另一个级数的敛散性。',
          type: 'SINGLE_CHOICE',
          difficulty: 'EASY',
          estimatedMinutes: 5,
        },
        suggestedDueAt: null,
        status: 'ACTIVE',
        acceptedTaskId: null,
        createdAt: '2026-12-21T10:00:00+08:00',
        expiresAt: null,
      }],
    })
  })

  it('题干按数学公式排版，更新时间不直接显示 ISO 字符串', async () => {
    const wrapper = mount(WrongBookPage, {
      global: { plugins: [ElementPlus] },
    })
    await flushPromises()

    expect(wrapper.find('.wrongbook__stem .katex').exists()).toBe(true)
    expect(wrapper.find('.wrongbook__stem').text()).not.toContain('^')
    expect(wrapper.find('.wrongbook__stem').text()).not.toContain('∑(')
    expect(wrapper.find('time').text()).toBe('2026-12-20 15:31')
    expect(wrapper.find('time').attributes('datetime')).toBe('2026-12-20T15:31:15+08:00')
    expect(wrapper.get('[data-test="wrongbook-recommendation"]').text()).toContain('错题强化')
    expect(getWrongQuestionRecommendationsMock).toHaveBeenCalledWith(101)

    await wrapper.get('[data-test="wrongbook-recommendation-practice"]').trigger('click')
    expect(pushMock).toHaveBeenCalledWith({
      name: 'PracticeQuestion',
      params: { questionId: 202 },
      query: { recommendationId: '901', subject: '数学一' },
    })

    wrapper.unmount()
  })
})
