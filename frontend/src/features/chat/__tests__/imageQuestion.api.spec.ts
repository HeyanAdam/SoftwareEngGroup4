/**
 * 拍照搜题接口层单测（文档 10.3 要求的 imageQuestion.api.spec.ts）
 *
 * 只验证「请求怎么发」：路径、表单字段名、camelCase body、幂等键，
 * 不验证真实网络，upload / post / get 全部替换掉。
 */

import { beforeEach, describe, expect, it, vi } from 'vitest'

const upload = vi.fn()
const post = vi.fn()
const get = vi.fn()
const createIdempotencyKey = vi.fn(() => 'idem-fixed')

vi.mock('../../../shared/api/request', () => ({
  upload: (...args: unknown[]) => upload(...args),
  post: (...args: unknown[]) => post(...args),
  get: (...args: unknown[]) => get(...args),
  createIdempotencyKey: () => createIdempotencyKey(),
}))

import {
  IMAGE_QUESTION_PATHS,
  cancelImageQuestionTask,
  createImageQuestionTask,
  fetchImageQuestionTask,
  refreshPreviewUrl,
  retryImageQuestionTask,
  uploadQuestionImage,
} from '../imageQuestion.api'

describe('imageQuestion.api', () => {
  beforeEach(() => {
    upload.mockReset()
    post.mockReset()
    get.mockReset()
  })

  it('上传走 multipart，表单字段名必须是 file', async () => {
    upload.mockResolvedValue({ fileId: 1 })
    const blob = new Blob(['x'], { type: 'image/png' })

    await uploadQuestionImage(blob, 'q.png')

    const [path, form] = upload.mock.calls[0] as [string, FormData]
    expect(path).toBe('/question-images')
    expect(form).toBeInstanceOf(FormData)
    const files = form.getAll('file')
    expect(files).toHaveLength(1)
    expect((files[0] as File).name).toBe('q.png')
  })

  it('上传进度回调把 loaded/total 折算成 0-100 的整数', async () => {
    upload.mockImplementation(
      async (_path: string, _form: FormData, options?: { onUploadProgress?: (e: ProgressEvent) => void }) => {
        options?.onUploadProgress?.({ loaded: 50, total: 100 } as ProgressEvent)
        options?.onUploadProgress?.({ loaded: 200, total: 100 } as ProgressEvent)
        return { fileId: 1 }
      },
    )
    const seen: number[] = []
    await uploadQuestionImage(new Blob(['x']), 'q.png', (p) => seen.push(p))
    expect(seen).toEqual([50, 100])
  })

  it('创建任务用 camelCase 字段并带 Idempotency-Key', async () => {
    post.mockResolvedValue({ taskId: 9, status: 'QUEUED' })

    await createImageQuestionTask(12, '  第三步为什么  ', 'idem-1')

    const [path, body, options] = post.mock.calls[0] as [
      string,
      Record<string, unknown>,
      { headers: Record<string, string> },
    ]
    expect(path).toBe('/image-question-tasks')
    expect(body).toEqual({ fileId: 12, extraQuestion: '第三步为什么' })
    expect(options.headers['Idempotency-Key']).toBe('idem-1')
  })

  it('extraQuestion 为空时传 null，不传空字符串', async () => {
    post.mockResolvedValue({ taskId: 9, status: 'QUEUED' })
    await createImageQuestionTask(12, '   ')
    const [, body] = post.mock.calls[0] as [string, Record<string, unknown>]
    expect(body.extraQuestion).toBeNull()
  })

  it('不传幂等键时自动生成一个', async () => {
    post.mockResolvedValue({ taskId: 9, status: 'QUEUED' })
    await createImageQuestionTask(12)
    const [, , options] = post.mock.calls[0] as [string, unknown, { headers: Record<string, string> }]
    expect(options.headers['Idempotency-Key']).toBe('idem-fixed')
  })

  it('查询、重试、取消、刷新预览地址都打到冻结路径', async () => {
    get.mockResolvedValue({ taskId: 9, status: 'PROCESSING' })
    await fetchImageQuestionTask(9)
    expect(get.mock.calls[0][0]).toBe('/image-question-tasks/9')

    post.mockResolvedValue({ taskId: 9, status: 'QUEUED' })
    await retryImageQuestionTask(9)
    expect(post.mock.calls[0][0]).toBe('/image-question-tasks/9/retry')

    post.mockResolvedValue(undefined)
    await cancelImageQuestionTask(9)
    expect(post.mock.calls[1][0]).toBe('/image-question-tasks/9/cancel')

    get.mockResolvedValue({ url: 'https://minio/x.png', expiresInMinutes: 60 })
    const url = await refreshPreviewUrl(9)
    expect(get.mock.calls[1][0]).toBe('/files/9/content')
    expect(url).toBe('https://minio/x.png')
  })

  it('路径常量与后端契约一致', () => {
    expect(IMAGE_QUESTION_PATHS.upload).toBe('/question-images')
    expect(IMAGE_QUESTION_PATHS.tasks).toBe('/image-question-tasks')
    expect(IMAGE_QUESTION_PATHS.task(3)).toBe('/image-question-tasks/3')
  })
})