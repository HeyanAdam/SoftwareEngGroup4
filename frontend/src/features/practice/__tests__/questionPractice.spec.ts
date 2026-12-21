import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const routeMock = vi.hoisted(() => ({
  params: { questionId: '61' },
  query: { subject: '数学一' },
}))
const routerMock = vi.hoisted(() => ({
  push: vi.fn(() => Promise.resolve()),
  replace: vi.fn(() => Promise.resolve()),
}))
const fetchPracticeBank = vi.hoisted(() => vi.fn())
const fetchPracticeQuestion = vi.hoisted(() => vi.fn())
const startPracticeAttempt = vi.hoisted(() => vi.fn())
const submitPracticeAttempt = vi.hoisted(() => vi.fn())
const fetchRealtimeRecommendations = vi.hoisted(() => vi.fn())

vi.mock('vue-router', () => ({
  useRoute: () => routeMock,
  useRouter: () => routerMock,
}))

vi.mock('../api/practice.api', () => ({
  fetchPracticeBank: () => fetchPracticeBank(),
  fetchPracticeQuestion: () => fetchPracticeQuestion(),
  startPracticeAttempt: (...args: unknown[]) => startPracticeAttempt(...args),
  submitPracticeAttempt: (...args: unknown[]) => submitPracticeAttempt(...args),
}))

vi.mock('../../chat/recommendation.api', () => ({
  fetchRealtimeRecommendations: (...args: unknown[]) => fetchRealtimeRecommendations(...args),
}))

import QuestionPracticePage from '../QuestionPracticePage.vue'

describe('QuestionPracticePage 错题实时推荐', () => {
  beforeEach(() => {
    routerMock.push.mockClear()
    routerMock.replace.mockClear()
    fetchPracticeBank.mockReset()
    fetchPracticeQuestion.mockReset()
    startPracticeAttempt.mockReset()
    submitPracticeAttempt.mockReset()
    fetchRealtimeRecommendations.mockReset()

    fetchPracticeQuestion.mockResolvedValue({
      id: 61,
      questionCode: 'Q_MATH1_001',
      type: 'SHORT_ANSWER',
      difficulty: 'MEDIUM',
      stem: '求该事件的概率。',
      options: {},
      knowledgePoints: [{ id: 18, name: '全概率公式' }],
    })
    startPracticeAttempt.mockResolvedValue({
      attemptId: 701,
      questionId: 61,
      status: 'STARTED',
      startedAt: '2026-12-21T10:00:00+08:00',
    })
    submitPracticeAttempt.mockResolvedValue({
      attemptId: 701,
      correct: false,
      correctAnswer: '0.5',
      explanation: '使用全概率公式。',
      knowledgePointState: {
        knowledgePointId: 18,
        masteryScore: 0.2,
        weaknessLabel: '需要巩固',
      },
    })
    fetchPracticeBank.mockResolvedValue({
      subject: '数学一',
      label: '数学一',
      total: 40,
      answered: 1,
      nextQuestionId: 62,
      completed: false,
    })
    fetchRealtimeRecommendations.mockResolvedValue({
      generatedAt: '2026-12-21T10:00:01+08:00',
      items: [{
        id: 901,
        scene: 'REALTIME_PROFILE',
        contextType: 'KNOWLEDGE_POINT',
        contextId: 18,
        type: 'QUESTION',
        title: '错题巩固：完成 1 道全概率公式基础应用',
        reason: '最近 30 分钟内答错 1 道题，系统已避开刚做过的原题。',
        reasonTags: ['错题强化', '同题型备选', '新题'],
        actionType: 'CREATE_TASK',
        actionLabel: '加入今日计划',
        actionPath: null,
        score: 1.05,
        estimatedMinutes: 8,
        subject: '数学一',
        knowledgePoint: { id: 18, code: 'KP_MATH1_001', name: '全概率公式' },
        question: {
          id: 62,
          stemPreview: '袋中取出两个球，求目标事件概率。',
          type: 'SHORT_ANSWER',
          difficulty: 'MEDIUM',
          estimatedMinutes: 8,
        },
        suggestedDueAt: null,
        status: 'ACTIVE',
        acceptedTaskId: null,
        createdAt: '2026-12-21T10:00:01+08:00',
        expiresAt: null,
      }],
    })
  })

  it('答错后立即展示题库错题推荐，并携带推荐 ID 进入推荐题', async () => {
    const wrapper = mount(QuestionPracticePage, {
      global: { plugins: [ElementPlus] },
    })
    await flushPromises()

    await wrapper.find('textarea').setValue('0.4')
    const submit = wrapper.findAll('button').find((button) => button.text().includes('提交答案'))
    await submit?.trigger('click')
    await flushPromises()

    expect(fetchRealtimeRecommendations).toHaveBeenCalledWith(3)
    expect(wrapper.get('[data-test="wrong-recommendation"]').text()).toContain('错题强化')
    expect(wrapper.get('[data-test="wrong-recommendation"]').text()).toContain('最近 30 分钟内答错 1 道题')

    await wrapper.get('[data-test="practice-wrong-recommendation"]').trigger('click')

    expect(routerMock.replace).toHaveBeenCalledWith({
      name: 'PracticeQuestion',
      params: { questionId: 62 },
      query: { recommendationId: '901', subject: '数学一' },
    })
  })
})
