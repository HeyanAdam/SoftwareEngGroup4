import { describe, expect, it, vi } from 'vitest'

const getMock = vi.fn()
vi.mock('../../../shared/api/request', () => ({
  get: (...args: unknown[]) => getMock(...args),
  post: vi.fn(),
}))

import { getWrongQuestions, WRONG_QUESTION_PATHS } from '../api/wrongQuestion.api'

describe('getWrongQuestions（手册 §7.1 新分页口径）', () => {
  it('默认 page=1、size=20', async () => {
    getMock.mockResolvedValue({ items: [], total: 0 })
    await getWrongQuestions()
    expect(getMock).toHaveBeenCalledWith(
      WRONG_QUESTION_PATHS.list,
      expect.objectContaining({ params: expect.objectContaining({ page: 1, size: 20 }) }),
    )
  })

  it('size 上限 100，防止超大页', async () => {
    getMock.mockResolvedValue({ items: [], total: 0 })
    await getWrongQuestions({ size: 500 })
    expect(getMock).toHaveBeenCalledWith(
      WRONG_QUESTION_PATHS.list,
      expect.objectContaining({ params: expect.objectContaining({ page: 1, size: 100 }) }),
    )
  })

  it('带上学科与知识点筛选', async () => {
    getMock.mockResolvedValue({ items: [], total: 0 })
    await getWrongQuestions({ subject: '数学一', knowledgePointId: 1024 })
    expect(getMock).toHaveBeenCalledWith(
      WRONG_QUESTION_PATHS.list,
      expect.objectContaining({
        params: expect.objectContaining({ subject: '数学一', knowledgePointId: 1024 }),
      }),
    )
  })
})
