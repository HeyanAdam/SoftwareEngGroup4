import { beforeEach, describe, expect, it, vi } from 'vitest'

const get = vi.fn()
const post = vi.fn()
const createIdempotencyKey = vi.fn(() => 'idem-interview')

vi.mock('../../../shared/api/request', () => ({
  get: (...args: unknown[]) => get(...args),
  post: (...args: unknown[]) => post(...args),
  createIdempotencyKey: () => createIdempotencyKey(),
}))

import {
  analyzeInterviewSession,
  createInterviewSession,
  uploadInterviewMedia,
} from '../api'

type PostOptions = { headers: Record<string, string> }

describe('interview.api', () => {
  beforeEach(() => {
    get.mockReset()
    post.mockReset()
  })

  it('创建会话携带幂等键，并在重试时复用调用方传入的同一个键', async () => {
    post.mockResolvedValue({ sessionId: 9 })

    await createInterviewSession(12, 'idem-create')

    const [path, body, options] = post.mock.calls[0] as [
      string,
      Record<string, unknown>,
      PostOptions,
    ]
    expect(path).toBe('/interview/sessions')
    expect(body).toEqual({ questionId: 12 })
    expect(options.headers['Idempotency-Key']).toBe('idem-create')
  })

  it('分析会话携带幂等键；缺省时生成一个', async () => {
    post.mockResolvedValue({ status: 'ANALYZING' })

    await analyzeInterviewSession(9)

    const [path, body, options] = post.mock.calls[0] as [
      string,
      unknown,
      PostOptions,
    ]
    expect(path).toBe('/interview/sessions/9/analyze')
    expect(body).toBeUndefined()
    expect(options.headers['Idempotency-Key']).toBe('idem-interview')
  })

  it('绑定作答媒体不额外要求幂等头', async () => {
    post.mockResolvedValue({ status: 'READY' })

    await uploadInterviewMedia(9, 31, 42)

    const [path, body, options] = post.mock.calls[0] as [
      string,
      Record<string, unknown>,
      PostOptions | undefined,
    ]
    expect(path).toBe('/interview/sessions/9/media')
    expect(body).toEqual({ fileId: 31, durationSeconds: 42 })
    expect(options).toBeUndefined()
  })
})
