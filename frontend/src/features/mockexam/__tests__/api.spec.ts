import { describe, expect, it, vi } from 'vitest'
import { get, post } from '../../../shared/api/request'
import {
  createMockPaper,
  getMockPaper,
  listMockPapers,
  MOCK_EXAM_PATHS,
  submitMockPaper,
} from '../api/mockExam.api'

vi.mock('../../../shared/api/request', () => ({
  get: vi.fn(() => Promise.resolve(null)),
  post: vi.fn(() => Promise.resolve(null)),
}))

describe('模考接口适配层', () => {
  it('路径与契约一致，不新建 axios 实例', () => {
    expect(MOCK_EXAM_PATHS.list).toBe('/mock-papers')
    expect(MOCK_EXAM_PATHS.detail(500)).toBe('/mock-papers/500')
    expect(MOCK_EXAM_PATHS.submit(500)).toBe('/mock-papers/500/submit')
  })

  it('列表 page 从 1 起，size 上限 100', async () => {
    await listMockPapers()
    expect(get).toHaveBeenLastCalledWith('/mock-papers', { params: { page: 1, size: 20 } })

    await listMockPapers(2, 500)
    expect(get).toHaveBeenLastCalledWith('/mock-papers', { params: { page: 2, size: 100 } })
  })

  it('详情按 paperId 取，组卷走同一个 POST', async () => {
    await getMockPaper(500)
    expect(get).toHaveBeenLastCalledWith('/mock-papers/500')

    await createMockPaper({ subject: '专业课', questionCount: 5 })
    expect(post).toHaveBeenLastCalledWith('/mock-papers', { subject: '专业课', questionCount: 5 })
  })

  it('交卷把 answers 包在对象里，缺项由后端判错', async () => {
    await submitMockPaper(500, [{ questionId: 1001, answer: 'A' }])
    expect(post).toHaveBeenLastCalledWith('/mock-papers/500/submit', {
      answers: [{ questionId: 1001, answer: 'A' }],
    })
  })
})