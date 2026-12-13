/**
 * 图片附件在消息层单测（文档 10.3 要求的 ChatMessageAttachment.spec.ts）
 *
 * 覆盖两条容易漏的路径：
 * 1. 本地发消息时，带 imageTask 才生成 QUESTION_IMAGE 附件；
 * 2. 拉历史时，后端返回的 attachments 必须原样映射到视图层，否则刷新后图片丢失。
 */

import { describe, expect, it } from 'vitest'
import { createUserMessage, toViewMessage } from '../chat.messages'
import type { ChatMessageRecord } from '../types'

describe('聊天图片附件', () => {
  it('带预览地址发送时生成 QUESTION_IMAGE 附件', () => {
    const message = createUserMessage('已知栈的入栈顺序…', 1, {
      imageTaskId: 501,
      fileId: 101,
      previewUrl: 'https://minio/preview.png',
    })

    expect(message.imageTaskId).toBe(501)
    expect(message.attachments).toEqual([
      { type: 'QUESTION_IMAGE', fileId: 101, previewUrl: 'https://minio/preview.png' },
    ])
  })

  it('没有 imageTask 时不产生附件（普通文字答疑）', () => {
    const message = createUserMessage('普通问题')
    expect(message.attachments).toBeUndefined()
    expect(message.imageTaskId).toBeUndefined()
  })

  it('有 imageTask 但没有预览地址时只记录 imageTaskId', () => {
    const message = createUserMessage('题干', 1, {
      imageTaskId: 501,
      fileId: null,
      previewUrl: null,
    })
    expect(message.imageTaskId).toBe(501)
    expect(message.attachments).toBeUndefined()
  })

  it('历史消息里的 attachments 原样映射到视图层', () => {
    const record: ChatMessageRecord = {
      id: 88,
      conversationId: 3,
      userId: 2,
      clientMessageId: 'c-88',
      role: 'user',
      content: '栈的入栈顺序是 1 2 3',
      referencesJson: null,
      status: 'COMPLETED',
      lastSequence: 1,
      createTime: '2026-12-09T12:00:00',
      attachments: [
        { type: 'QUESTION_IMAGE', fileId: 101, previewUrl: 'https://minio/p.png?sign=1' },
      ],
    }

    const view = toViewMessage(record)

    expect(view.attachments).toHaveLength(1)
    expect(view.attachments?.[0].type).toBe('QUESTION_IMAGE')
    expect(view.attachments?.[0].previewUrl).toContain('sign=1')
  })

  it('历史里没有附件时视图层保持 undefined，不出现空数组', () => {
    const record: ChatMessageRecord = {
      id: 89,
      conversationId: 3,
      userId: 2,
      clientMessageId: 'c-89',
      role: 'assistant',
      content: '先复述题意…',
      referencesJson: null,
      status: 'COMPLETED',
      lastSequence: 2,
      createTime: '2026-12-09T12:00:10',
    }
    expect(toViewMessage(record).attachments).toBeUndefined()
  })
})