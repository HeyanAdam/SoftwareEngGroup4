import { describe, expect, it, vi } from 'vitest'

const getMock = vi.fn()
vi.mock('../../../shared/api/request', () => ({
  get: (...args: unknown[]) => getMock(...args),
}))

import { fetchKnowledgeStates, REPORT_PATHS } from '../api/knowledgeState.api'

describe('fetchKnowledgeStates（V1.0 §6.1 / 新分页口径）', () => {
  it('默认 page=1、size=20', async () => {
    getMock.mockResolvedValue({ items: [], total: 0 })
    await fetchKnowledgeStates()
    expect(getMock).toHaveBeenCalledWith(
      REPORT_PATHS.knowledgeStates,
      expect.objectContaining({ params: expect.objectContaining({ page: 1, size: 20 }) }),
    )
  })

  it('weakOnly 开启时透传', async () => {
    getMock.mockResolvedValue({ items: [], total: 0 })
    await fetchKnowledgeStates({ weakOnly: true })
    expect(getMock).toHaveBeenCalledWith(
      REPORT_PATHS.knowledgeStates,
      expect.objectContaining({ params: expect.objectContaining({ weakOnly: true }) }),
    )
  })
})
