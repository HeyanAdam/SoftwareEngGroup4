/**
 * 引导式答疑链路单测（文档 10.3 要求的 guidedAnswer.spec.ts）
 *
 * 重点验证文档 8.2 的边界在前端也成立：
 * - 识别完不能直接发，必须停在 CONFIRMING（题干可编辑）；
 * - 低置信度（<0.7）必须提示确认；
 * - 发送时必须把 imageTaskId 带上，否则后端无法重建题目上下文。
 */

import { describe, expect, it } from 'vitest'
import {
  LOW_CONFIDENCE,
  buildQuestionText,
  canSend,
  initialPickerState,
  pickerReducer,
  shouldWarnLowConfidence,
} from '../imageQuestion.task'
import { buildChatSendCommand, buildSendPayload } from '../chat.api'
import { composeQuestionContent } from '../chat.messages'
import type { ImageQuestionTaskView, QuestionRecognition } from '../imageQuestion.api'

const recognition: QuestionRecognition = {
  subject: '数据结构',
  questionText: '已知一个初始为空的栈，依次执行 push(1)、push(2)、pop()，写出出栈序列。',
  formulas: [],
  options: [],
  knowledgePoints: ['栈与队列'],
  confidence: 0.93,
}

const succeededView: ImageQuestionTaskView = {
  taskId: 501,
  status: 'SUCCEEDED',
  progress: 100,
  retryCount: 0,
  errorMessage: null,
  retryable: false,
  fileId: 101,
  extraQuestion: null,
  recognition,
}

describe('引导式答疑：识别确认边界', () => {
  it('识别完成先进入 CONFIRMING，此时不允许发送', () => {
    let state = initialPickerState()
    state = pickerReducer(state, { type: 'select', previewUrl: 'blob:1' })
    state = pickerReducer(state, { type: 'uploadStart' })
    state = pickerReducer(state, { type: 'uploadProgress', percent: 60 })
    state = pickerReducer(state, { type: 'uploaded', fileId: 101, previewUrl: 'blob:1' })
    state = pickerReducer(state, { type: 'recognizing', taskId: 501 })
    state = pickerReducer(state, { type: 'taskUpdated', view: succeededView })

    expect(state.stage).toBe('CONFIRMING')
    expect(state.recognition?.knowledgePoints).toContain('栈与队列')
    expect(canSend(state)).toBe(false)
  })

  it('用户确认后才允许发送', () => {
    let state = pickerReducer(initialPickerState(), { type: 'taskUpdated', view: succeededView })
    state = pickerReducer(state, { type: 'confirm' })
    expect(state.stage).toBe('READY_TO_SEND')
    expect(canSend(state)).toBe(true)
  })

  it('题干留空时回落到识别原文，不会发出空消息', () => {
    expect(buildQuestionText(recognition, '   ')).toBe(recognition.questionText)
    expect(buildQuestionText(recognition, '我改过的题干')).toBe('我改过的题干')
  })

  it('置信度 0.7 为分界：低于它必须提示确认', () => {
    expect(shouldWarnLowConfidence(LOW_CONFIDENCE - 0.01)).toBe(true)
    expect(shouldWarnLowConfidence(LOW_CONFIDENCE)).toBe(false)
    expect(shouldWarnLowConfidence(null)).toBe(false)
  })

  it('识别失败时进入 ERROR 并保留 retryable 标记', () => {
    const failedView: ImageQuestionTaskView = {
      ...succeededView,
      status: 'FAILED',
      recognition: null,
      errorMessage: '识别服务超时，请稍后重试',
      retryable: true,
    }
    const state = pickerReducer(initialPickerState(), { type: 'taskUpdated', view: failedView })
    expect(state.stage).toBe('ERROR')
    expect(state.retryable).toBe(true)
  })
})

describe('引导式答疑：发送载荷', () => {
  it('发送命令必须携带 imageTaskId，后端据此读取题目快照', () => {
    const payload = buildSendPayload(
      recognition.questionText,
      'c-1',
      3,
      null,
      501,
    )
    const command = buildChatSendCommand(payload)
    expect(command.type).toBe('chat.send')
    expect(command.data.imageTaskId).toBe(501)
    expect(command.data.content).toContain('push(1)')
  })

  it('普通文字答疑的 imageTaskId 传 null，不传 undefined', () => {
    const payload = buildSendPayload('普通问题', 'c-2', 3, null)
    const command = buildChatSendCommand(payload)
    expect(command.data.imageTaskId).toBeNull()
  })

  it('学生基于识别结果提问时，提问单独上行，题干不被改写', () => {
    const payload = buildSendPayload(
      recognition.questionText,
      'c-3',
      3,
      null,
      501,
      '为什么先判断栈空？',
    )
    const command = buildChatSendCommand(payload)
    expect(command.data.content).toBe(recognition.questionText)
    expect(command.data.askedQuestion).toBe('为什么先判断栈空？')
  })

  it('没有额外提问时 askedQuestion 传 null', () => {
    const command = buildChatSendCommand(buildSendPayload('题干', 'c-4', 3, null, 501))
    expect(command.data.askedQuestion).toBeNull()
  })

  it('本地气泡与后端同口径：题干在前，提问单独成段', () => {
    expect(composeQuestionContent('题干', ' 为什么？ ')).toBe('题干\n\n我的问题：为什么？')
    expect(composeQuestionContent('题干', '   ')).toBe('题干')
    expect(composeQuestionContent('题干')).toBe('题干')
  })
})