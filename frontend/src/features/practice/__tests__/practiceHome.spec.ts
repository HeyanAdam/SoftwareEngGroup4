import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const routerMock = vi.hoisted(() => ({
  push: vi.fn(() => Promise.resolve()),
}))
const fetchPracticeBanks = vi.hoisted(() => vi.fn())

vi.mock('vue-router', () => ({
  useRouter: () => routerMock,
}))

vi.mock('../api/practice.api', () => ({
  fetchPracticeBanks: () => fetchPracticeBanks(),
}))

import PracticeHomePage from '../PracticeHomePage.vue'

describe('PracticeHomePage', () => {
  beforeEach(() => {
    routerMock.push.mockClear()
    fetchPracticeBanks.mockReset()
  })

  it('只展示数一和 408 两个总入口，并从第一道未答题继续', async () => {
    fetchPracticeBanks.mockResolvedValue([
      {
        subject: '数学一',
        label: '数学一',
        total: 60,
        answered: 12,
        nextQuestionId: 88,
        completed: false,
      },
      {
        subject: 'CS408',
        label: '408',
        total: 200,
        answered: 0,
        nextQuestionId: 101,
        completed: false,
      },
    ])

    const wrapper = mount(PracticeHomePage, {
      global: { plugins: [ElementPlus] },
    })
    await flushPromises()

    expect(wrapper.text()).toContain('数学一')
    expect(wrapper.text()).toContain('408')
    expect(wrapper.text()).toContain('60 题')
    expect(wrapper.text()).toContain('200 题')

    const continueButton = wrapper.findAll('button').find((button) => button.text().includes('继续练习'))
    await continueButton?.trigger('click')

    expect(routerMock.push).toHaveBeenCalledWith({
      name: 'PracticeQuestion',
      params: { questionId: 88 },
      query: { subject: '数学一' },
    })
  })

  it('全部完成后进入题库完成页', async () => {
    fetchPracticeBanks.mockResolvedValue([
      {
        subject: '数学一',
        label: '数学一',
        total: 60,
        answered: 60,
        nextQuestionId: null,
        completed: true,
      },
    ])

    const wrapper = mount(PracticeHomePage, {
      global: { plugins: [ElementPlus] },
    })
    await flushPromises()

    const completeButton = wrapper.findAll('button').find((button) => button.text().includes('查看完成情况'))
    await completeButton?.trigger('click')

    expect(routerMock.push).toHaveBeenCalledWith({
      name: 'PracticeBank',
      params: { subject: '数学一' },
    })
  })
})
