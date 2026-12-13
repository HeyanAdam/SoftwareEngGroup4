/**
 * 拍照搜题纯逻辑单测（文档第 12 章前端用例）。
 *
 * 只覆盖状态机、题干拼装、置信度告警与轮询终态，canvas 相关函数依赖真实浏览器，不在此测。
 */
import { describe, expect, it, vi } from 'vitest'
import type { ImageQuestionTaskView, QuestionRecognition } from '../imageQuestion.api'
import {
  TaskPollTimeoutError,
  buildQuestionText,
  canSend,
  initialPickerState,
  isBusy,
  pickerReducer,
  pollImageTask,
  progressOf,
  shouldWarnLowConfidence,
  statusLabel,
  type PickerState,
} from '../imageQuestion.task'

const recognition: QuestionRecognition = {
  questionText: '求 AVL 树在插入序列后的根节点',
  subject: 'MAJOR',
  knowledgePoints: ['平衡二叉树'],
  formulas: ['O(log n)'],
  options: [{ key: 'A', text: '12' }, { key: 'B', text: '15' }],
  confidence: 0.93,
}

function view(status: ImageQuestionTaskView['status'], extra: Partial<ImageQuestionTaskView> = {}): ImageQuestionTaskView {
  return {
    taskId: 101,
    status,
    progress: 0,
    retryCount: 0,
    errorMessage: null,
    retryable: false,
    fileId: 7,
    extraQuestion: null,
    recognition: null,
    ...extra,
  }
}

function run(events: Parameters<typeof pickerReducer>[1][]): PickerState {
  return events.reduce(pickerReducer, initialPickerState())
}

describe('pickerReducer 状态机', () => {
  it('从选图走到可发送，全程阶段与进度符合契约', () => {
    const selected = pickerReducer(initialPickerState(), { type: 'select', previewUrl: 'blob:1' })
    expect(selected.stage).toBe('SELECTED')
    expect(canSend(selected)).toBe(false)

    const uploading = pickerReducer(selected, { type: 'uploadStart' })
    expect(uploading.stage).toBe('UPLOADING')
    expect(isBusy(uploading)).toBe(true)

    const uploaded = pickerReducer(
      pickerReducer(uploading, { type: 'uploadProgress', percent: 120 }),
      { type: 'uploaded', fileId: 7, previewUrl: 'blob:1' },
    )
    expect(uploaded.stage).toBe('RECOGNIZING')
    expect(uploaded.progress).toBe(0)

    const recognizing = pickerReducer(uploaded, { type: 'recognizing', taskId: 101 })
    expect(recognizing.taskId).toBe(101)

    const succeeded = pickerReducer(recognizing, {
      type: 'taskUpdated',
      view: view('SUCCEEDED', { progress: 100, recognition }),
    })
    expect(succeeded.stage).toBe('CONFIRMING')
    expect(succeeded.progress).toBe(100)
    expect(succeeded.recognition?.questionText).toBe(recognition.questionText)

    const ready = pickerReducer(succeeded, { type: 'confirm' })
    expect(ready.stage).toBe('READY_TO_SEND')
    expect(canSend(ready)).toBe(true)

    const sent = pickerReducer(ready, { type: 'sent' })
    expect(sent).toEqual(initialPickerState())
  })

  it('识别失败进入 ERROR，并按后端 retryable 决定是否给重试', () => {
    const state = run([
      { type: 'select', previewUrl: 'blob:1' },
      { type: 'uploaded', fileId: 7, previewUrl: 'blob:1' },
      { type: 'recognizing', taskId: 101 },
      { type: 'taskUpdated', view: view('FAILED', { errorMessage: '图片模糊', retryable: true }) },
    ])
    expect(state.stage).toBe('ERROR')
    expect(state.errorMessage).toBe('图片模糊')
    expect(state.retryable).toBe(true)
    expect(isBusy(state)).toBe(false)
  })

  it('处理中不暴露发送能力，进度只增不减', () => {
    const first = pickerReducer(
      { ...initialPickerState(), stage: 'RECOGNIZING', taskId: 101 },
      { type: 'taskUpdated', view: view('PROCESSING', { progress: 40 }) },
    )
    expect(first.progress).toBe(40)
    const back = pickerReducer(first, { type: 'taskUpdated', view: view('PROCESSING', { progress: 20 }) })
    expect(back.progress).toBe(40)
    expect(canSend(back)).toBe(false)
  })
})

describe('题干与置信度', () => {
  it('用户编辑过就用编辑后的文本', () => {
    expect(buildQuestionText(recognition, '  我这道题不会  ')).toBe('我这道题不会')
  })

  it('未编辑时回落识别原文，都没有则空串', () => {
    expect(buildQuestionText(recognition, '   ')).toBe(recognition.questionText)
    expect(buildQuestionText(null, '')).toBe('')
  })

  it('置信度低于 0.7 必须提示，未知不提示', () => {
    expect(shouldWarnLowConfidence(0.42)).toBe(true)
    expect(shouldWarnLowConfidence(0.93)).toBe(false)
    expect(shouldWarnLowConfidence(null)).toBe(false)
    expect(shouldWarnLowConfidence(undefined)).toBe(false)
  })
})

describe('progressOf 与状态文案', () => {
  it('排队 10、处理中夹在 30–95、终态 100', () => {
    expect(progressOf(view('QUEUED'))).toBe(10)
    expect(progressOf(view('PROCESSING', { progress: 0 }))).toBe(30)
    expect(progressOf(view('PROCESSING', { progress: 99 }))).toBe(95)
    expect(progressOf(view('SUCCEEDED'))).toBe(100)
  })

  it('对外状态都有中文文案', () => {
    expect(statusLabel('SUCCEEDED')).toBe('识别完成')
    expect(statusLabel('CANCELLED')).toBe('已取消')
  })
})

describe('pollImageTask 轮询', () => {
  it('遇到终态立即返回，不额外 sleep', async () => {
    const sleep = vi.fn(async () => {})
    const fetchTask = vi.fn(async () => view('SUCCEEDED', { recognition }))
    const result = await pollImageTask(101, { fetchTask, sleep })
    expect(result.status).toBe('SUCCEEDED')
    expect(fetchTask).toHaveBeenCalledTimes(1)
    expect(sleep).not.toHaveBeenCalled()
  })

  it('失败是业务态，正常返回不抛异常', async () => {
    const result = await pollImageTask(101, {
      fetchTask: async () => view('FAILED', { errorMessage: '识别超时' }),
      sleep: async () => {},
    })
    expect(result.status).toBe('FAILED')
    expect(result.errorMessage).toBe('识别超时')
  })

  it('超过超时时间抛出 TaskPollTimeoutError', async () => {
    let clock = 0
    await expect(
      pollImageTask(101, {
        timeoutMs: 1000,
        intervalMs: 500,
        fetchTask: async () => view('PROCESSING', { progress: 50 }),
        sleep: async (ms) => {
          clock += ms
        },
        now: () => clock,
      }),
    ).rejects.toBeInstanceOf(TaskPollTimeoutError)
  })

  it('每次轮询结果都回调给页面刷新进度', async () => {
    const updates: string[] = []
    let round = 0
    await pollImageTask(101, {
      fetchTask: async () => {
        round += 1
        return round < 3 ? view('PROCESSING', { progress: round * 30 }) : view('SUCCEEDED', { recognition })
      },
      onUpdate: (item) => updates.push(item.status),
      sleep: async () => {},
    })
    expect(updates).toEqual(['PROCESSING', 'PROCESSING', 'SUCCEEDED'])
  })
})