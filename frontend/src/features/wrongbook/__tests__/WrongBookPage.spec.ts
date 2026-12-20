// @vitest-environment jsdom
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const { getWrongQuestionsMock, markQuestionMasteredMock, pushMock } = vi.hoisted(() => ({
  getWrongQuestionsMock: vi.fn(),
  markQuestionMasteredMock: vi.fn(),
  pushMock: vi.fn(),
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: pushMock }),
}))

vi.mock('../api/wrongQuestion.api', () => ({
  getWrongQuestions: getWrongQuestionsMock,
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

    wrapper.unmount()
  })
})
