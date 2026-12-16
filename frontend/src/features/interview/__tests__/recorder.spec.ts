/**
 * lib/recorder.ts 单测：mime 探测顺序、权限错误识别、双倒计时流程与 cleanup 幂等。
 *
 * jsdom 没有 MediaRecorder / getUserMedia / URL.createObjectURL，全部用假实现注入，
 * 不打真实设备与网络。
 */
import { afterEach, beforeEach, describe, expect, it, vi, type Mock } from 'vitest'
import {
  InterviewRecorder,
  MIME_CANDIDATES,
  RecorderError,
  pickMimeType,
  toRecorderError,
} from '../lib/recorder'

// ============ 浏览器 API 假实现 ============

type DataAvailableHandler = (event: { data: Blob }) => void

class MockMediaRecorder {
  /** 每个用例按需覆盖：默认 vp9 与 webm 都支持 */
  static supportedMimes: string[] = ['video/webm;codecs=vp9,opus', 'video/webm']

  static instances: MockMediaRecorder[] = []

  static isTypeSupported(mime: string): boolean {
    return MockMediaRecorder.supportedMimes.includes(mime)
  }

  state: 'inactive' | 'recording' | 'paused' = 'inactive'

  mimeType: string

  ondataavailable: DataAvailableHandler | null = null

  onstop: (() => void) | null = null

  startCalls = 0

  constructor(_stream: MediaStream, options?: MediaRecorderOptions) {
    this.mimeType = options?.mimeType ?? ''
    MockMediaRecorder.instances.push(this)
  }

  start(): void {
    this.startCalls += 1
    this.state = 'recording'
  }

  /** 真实实现先吐 data 再触发 stop，这里保持同序 */
  stop(): void {
    if (this.state === 'inactive') throw new Error('InvalidStateError')
    this.state = 'inactive'
    this.ondataavailable?.({ data: new Blob(['video-chunk'], { type: this.mimeType || 'video/webm' }) })
    this.onstop?.()
  }
}

function createTrackMock(): MediaStreamTrack {
  return { stop: vi.fn(), readyState: 'live' } as unknown as MediaStreamTrack
}

let tracks: MediaStreamTrack[]
let getUserMedia: ReturnType<typeof vi.fn>
let createObjectURL: Mock<(obj: Blob | MediaSource) => string>
let revokeObjectURL: Mock<(url: string) => void>

beforeEach(() => {
  vi.useFakeTimers()
  MockMediaRecorder.instances = []
  MockMediaRecorder.supportedMimes = ['video/webm;codecs=vp9,opus', 'video/webm']
  vi.stubGlobal('MediaRecorder', MockMediaRecorder)

  tracks = [createTrackMock(), createTrackMock()]
  getUserMedia = vi.fn().mockResolvedValue({ getTracks: () => tracks })
  Object.defineProperty(navigator, 'mediaDevices', {
    configurable: true,
    value: { getUserMedia },
  })

  createObjectURL = vi.fn((_obj: Blob | MediaSource) => 'blob:mock-preview')
  revokeObjectURL = vi.fn((_url: string) => undefined)
  URL.createObjectURL = createObjectURL
  URL.revokeObjectURL = revokeObjectURL
})

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

async function recordSeconds(recorder: InterviewRecorder, prepare: number, answer: number): Promise<void> {
  await recorder.requestMedia()
  recorder.start(prepare, answer)
  vi.advanceTimersByTime((prepare + answer) * 1000)
}

// ============ pickMimeType ============

describe('pickMimeType 探测顺序', () => {
  it('契约顺序：vp9+opus 优先，其次裸 webm，全不支持回落空串', () => {
    expect(MIME_CANDIDATES).toEqual(['video/webm;codecs=vp9,opus', 'video/webm', ''])

    expect(pickMimeType(() => true)).toBe('video/webm;codecs=vp9,opus')

    MockMediaRecorder.supportedMimes = ['video/webm']
    expect(pickMimeType((mime) => MockMediaRecorder.isTypeSupported(mime))).toBe('video/webm')

    MockMediaRecorder.supportedMimes = []
    expect(pickMimeType((mime) => MockMediaRecorder.isTypeSupported(mime))).toBe('')
  })

  it('isTypeSupported 抛异常时跳过该候选继续探测', () => {
    const result = pickMimeType((mime) => {
      if (mime.includes('vp9')) throw new Error('boom')
      return true
    })
    expect(result).toBe('video/webm')
  })
})

// ============ 权限与设备错误识别 ============

describe('requestMedia 错误识别', () => {
  it('成功时按契约请求 video + audio', async () => {
    const recorder = new InterviewRecorder()
    const stream = await recorder.requestMedia()
    expect(getUserMedia).toHaveBeenCalledWith({ video: true, audio: true })
    expect(stream.getTracks()).toHaveLength(2)
  })

  it('权限拒绝（NotAllowedError）抛出 reason=permission-denied，消息含中文指引', async () => {
    getUserMedia.mockRejectedValue(Object.assign(new Error('denied'), { name: 'NotAllowedError' }))
    const recorder = new InterviewRecorder()
    const error = await recorder.requestMedia().catch((caught: unknown) => caught)
    expect(error).toBeInstanceOf(RecorderError)
    expect((error as RecorderError).reason).toBe('permission-denied')
    expect((error as RecorderError).message).toContain('权限')
    expect((error as RecorderError).message).toContain('地址栏')
  })

  it('设备缺失（NotFoundError）抛出 reason=device-missing', async () => {
    getUserMedia.mockRejectedValue(Object.assign(new Error('no device'), { name: 'NotFoundError' }))
    const recorder = new InterviewRecorder()
    await expect(recorder.requestMedia()).rejects.toMatchObject({ reason: 'device-missing' })
  })

  it('toRecorderError 对未知错误回落 unknown', () => {
    expect(toRecorderError(new Error('随便')).reason).toBe('unknown')
    expect(toRecorderError(null).reason).toBe('unknown')
  })
})

// ============ 不具备录制能力的原因区分 ============

describe('unsupportedReason 区分非安全上下文与浏览器不支持', () => {
  it('环境齐备时为 null', () => {
    expect(new InterviewRecorder().unsupportedReason()).toBeNull()
    expect(new InterviewRecorder().isSupported()).toBe(true)
  })

  it('非安全上下文（局域网 HTTP）：mediaDevices 不暴露，报 insecure-context 并指引 HTTPS', async () => {
    Object.defineProperty(navigator, 'mediaDevices', { configurable: true, value: undefined })
    vi.stubGlobal('isSecureContext', false)

    const recorder = new InterviewRecorder()
    expect(recorder.unsupportedReason()).toBe('insecure-context')
    expect(recorder.isSupported()).toBe(false)

    const error = await recorder.requestMedia().catch((caught: unknown) => caught)
    expect(error).toBeInstanceOf(RecorderError)
    expect((error as RecorderError).reason).toBe('insecure-context')
    expect((error as RecorderError).message).toContain('HTTPS')
    expect((error as RecorderError).message).toContain('localhost')
  })

  it('安全上下文下仍缺 mediaDevices：报 unsupported，不误导成 HTTPS 问题', async () => {
    Object.defineProperty(navigator, 'mediaDevices', { configurable: true, value: undefined })
    vi.stubGlobal('isSecureContext', true)

    const recorder = new InterviewRecorder()
    expect(recorder.unsupportedReason()).toBe('unsupported')
    await expect(recorder.requestMedia()).rejects.toMatchObject({ reason: 'unsupported' })
  })

  it('缺少 MediaRecorder：报 unsupported', () => {
    vi.stubGlobal('MediaRecorder', undefined)
    expect(new InterviewRecorder().unsupportedReason()).toBe('unsupported')
  })
})

// ============ 准备倒计时 + 录制倒计时 ============

describe('双倒计时流程', () => {
  it('准备倒计时到 0 自动进入录制，录制到 0 自动停止并产出结果', async () => {
    const onAutoStop = vi.fn()
    const recorder = new InterviewRecorder({ onAutoStop })
    await recorder.requestMedia()

    recorder.start(2, 3)
    expect(recorder.phase.value).toBe('preparing')
    expect(recorder.remainingSeconds.value).toBe(2)

    vi.advanceTimersByTime(1000)
    expect(recorder.remainingSeconds.value).toBe(1)
    expect(recorder.phase.value).toBe('preparing')

    vi.advanceTimersByTime(1000)
    expect(recorder.phase.value).toBe('recording')
    expect(recorder.remainingSeconds.value).toBe(3)

    // 自动停止链路里有 Promise 回调（onAutoStop），用 async 版本推进以冲刷微任务
    await vi.advanceTimersByTimeAsync(3000)
    expect(recorder.phase.value).toBe('recorded')
    expect(onAutoStop).toHaveBeenCalledTimes(1)

    const result = recorder.result
    expect(result).not.toBeNull()
    expect(result?.blob.size).toBeGreaterThan(0)
    expect(result?.durationSeconds).toBe(3)
    expect(result?.mimeType).toBe('video/webm;codecs=vp9,opus')
    expect(result?.previewUrl).toBe('blob:mock-preview')
    expect(createObjectURL).toHaveBeenCalledTimes(1)

    // 录制结束即释放摄像头（track 停止），预览地址保留到 cleanup
    expect(vi.mocked(tracks[0]!.stop)).toHaveBeenCalledTimes(1)
    expect(vi.mocked(tracks[1]!.stop)).toHaveBeenCalledTimes(1)
    expect(revokeObjectURL).not.toHaveBeenCalled()
  })

  it('MediaRecorder 用探测出的第一个受支持 mime 构造', async () => {
    MockMediaRecorder.supportedMimes = ['video/webm']
    const recorder = new InterviewRecorder()
    await recordSeconds(recorder, 0, 1)
    const instance = MockMediaRecorder.instances[0]
    expect(instance?.mimeType).toBe('video/webm')
  })

  it('手动提前停止：durationSeconds 取实际录制秒数，停止后倒计时不再走', async () => {
    const recorder = new InterviewRecorder()
    await recorder.requestMedia()
    recorder.start(0, 10)
    expect(recorder.phase.value).toBe('recording')

    vi.advanceTimersByTime(4000)
    const result = await recorder.stop()
    expect(result.durationSeconds).toBe(4)
    expect(recorder.phase.value).toBe('recorded')

    // 停止后原倒计时定时器必须已清掉
    vi.advanceTimersByTime(5000)
    expect(recorder.remainingSeconds.value).toBe(0)
    expect(recorder.phase.value).toBe('recorded')

    // 重复 stop 返回同一结果，不重复 produce
    const again = await recorder.stop()
    expect(again).toBe(result)
    expect(createObjectURL).toHaveBeenCalledTimes(1)
  })

  it('prepareSeconds=0 时立即进入录制', async () => {
    const recorder = new InterviewRecorder()
    await recorder.requestMedia()
    recorder.start(0, 2)
    expect(recorder.phase.value).toBe('recording')
    expect(recorder.remainingSeconds.value).toBe(2)
  })

  it('cancel 丢弃结果、revoke 预览并回到 idle', async () => {
    const recorder = new InterviewRecorder()
    await recordSeconds(recorder, 0, 2)
    expect(recorder.phase.value).toBe('recorded')

    recorder.cancel()
    expect(recorder.phase.value).toBe('idle')
    expect(recorder.result).toBeNull()
    expect(revokeObjectURL).toHaveBeenCalledTimes(1)
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:mock-preview')
  })
})

// ============ cleanup 幂等 ============

describe('cleanup 幂等', () => {
  it('录制正常结束后连续 cleanup 多次：只 revoke 一次、track 只停一次、不抛错', async () => {
    const recorder = new InterviewRecorder()
    await recordSeconds(recorder, 1, 2)
    expect(recorder.phase.value).toBe('recorded')

    expect(() => {
      recorder.cleanup()
      recorder.cleanup()
      recorder.cleanup()
    }).not.toThrow()

    expect(revokeObjectURL).toHaveBeenCalledTimes(1)
    expect(vi.mocked(tracks[0]!.stop)).toHaveBeenCalledTimes(1)
    expect(vi.mocked(tracks[1]!.stop)).toHaveBeenCalledTimes(1)
    expect(recorder.result).toBeNull()
    expect(recorder.phase.value).toBe('idle')
    expect(recorder.remainingSeconds.value).toBe(0)
  })

  it('录制中 cleanup：停止 MediaRecorder、断开 track、清定时器', async () => {
    const recorder = new InterviewRecorder()
    await recorder.requestMedia()
    recorder.start(0, 10)
    vi.advanceTimersByTime(2000)
    expect(recorder.phase.value).toBe('recording')

    recorder.cleanup()
    const instance = MockMediaRecorder.instances[0]
    expect(instance?.state).toBe('inactive')
    expect(vi.mocked(tracks[0]!.stop)).toHaveBeenCalledTimes(1)

    // 定时器已清：再推进时间不应有任何状态变化，也不应触发 onstop 产出结果
    vi.advanceTimersByTime(20000)
    expect(recorder.phase.value).toBe('idle')
    expect(recorder.remainingSeconds.value).toBe(0)
    expect(recorder.result).toBeNull()
    expect(createObjectURL).not.toHaveBeenCalled()

    // 再次 cleanup 依旧幂等
    expect(() => recorder.cleanup()).not.toThrow()
    expect(vi.mocked(tracks[0]!.stop)).toHaveBeenCalledTimes(1)
  })

  it('idle 状态直接 cleanup（未开始录制）不抛错', () => {
    const recorder = new InterviewRecorder()
    expect(() => {
      recorder.cleanup()
      recorder.cleanup()
    }).not.toThrow()
    expect(recorder.phase.value).toBe('idle')
  })

  it('准备倒计时中 cleanup：清定时器且不启动录制', async () => {
    const recorder = new InterviewRecorder()
    await recorder.requestMedia()
    recorder.start(5, 3)
    vi.advanceTimersByTime(2000)
    recorder.cleanup()

    vi.advanceTimersByTime(10000)
    expect(recorder.phase.value).toBe('idle')
    expect(MockMediaRecorder.instances).toHaveLength(0)
  })
})
