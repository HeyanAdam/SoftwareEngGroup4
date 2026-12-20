/**
 * 引导式答疑链路单测（文档 10.3 要求的 guidedAnswer.spec.ts）
 *
 * 重点验证文档 8.2 的边界在前端也成立：
 * - 识别完成后不向学生展示识别结果，直接进入可发送态，由学生决定是否补充提问；
 * - 发送时必须把 imageTaskId 带上，否则后端无法重建题目上下文。
 */

import { describe, expect, it } from 'vitest'
import { canSend, initialPickerState, pickerReducer } from '../imageQuestion.task'
import { buildChatSendCommand, buildSendPayload } from '../chat.api'
import {
  composeQuestionContent,
  createUserMessage,
  toViewMessage,
  visibleContent,
} from '../chat.messages'
import type { ChatMessageRecord } from '../types'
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

describe('引导式答疑：识别完成后的可选提问', () => {
  it('识别完成直接进入可发送态，题干只留在状态里供发送使用', () => {
    let state = initialPickerState()
    state = pickerReducer(state, { type: 'select', previewUrl: 'blob:1' })
    state = pickerReducer(state, { type: 'uploadStart' })
    state = pickerReducer(state, { type: 'uploadProgress', percent: 60 })
    state = pickerReducer(state, { type: 'uploaded', fileId: 101, previewUrl: 'blob:1' })
    state = pickerReducer(state, { type: 'recognizing', taskId: 501 })
    state = pickerReducer(state, { type: 'taskUpdated', view: succeededView })

    expect(state.stage).toBe('READY_TO_SEND')
    expect(state.recognition?.questionText).toBe(recognition.questionText)
    expect(canSend(state)).toBe(true)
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

describe('引导式答疑：气泡不展示识别题干', () => {
  it('带提问的图片题只展示学生的提问', () => {
    const message = createUserMessage(
      composeQuestionContent(recognition.questionText, '为什么先判断栈空？'),
      3,
      { imageTaskId: 501, fileId: 101, previewUrl: 'https://minio/p.png' },
    )
    expect(visibleContent(message)).toBe('为什么先判断栈空？')
  })

  it('没有提问的图片题不展示任何文字，只留图片', () => {
    const message = createUserMessage(recognition.questionText, 3, {
      imageTaskId: 501,
      fileId: 101,
      previewUrl: 'https://minio/p.png',
    })
    expect(visibleContent(message)).toBe('')
  })

  it('历史消息按附件识别为图片题，同样不展示题干', () => {
    const record: ChatMessageRecord = {
      id: 88,
      conversationId: 3,
      userId: 2,
      clientMessageId: 'c-88',
      role: 'user',
      content: recognition.questionText,
      referencesJson: null,
      status: 'COMPLETED',
      lastSequence: 1,
      createTime: '2026-12-09T12:00:00',
      attachments: [{ type: 'QUESTION_IMAGE', fileId: 101, previewUrl: 'https://minio/p.png' }],
    }
    expect(visibleContent(toViewMessage(record))).toBe('')
  })

  it('普通文字答疑原样展示', () => {
    expect(visibleContent(createUserMessage('普通问题'))).toBe('普通问题')
  })
})