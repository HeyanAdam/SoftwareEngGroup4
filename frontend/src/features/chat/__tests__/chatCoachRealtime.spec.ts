/**
 * 答疑侧实时推荐纯函数单测（成员 E）
 *
 * 覆盖指南第 17 章：
 * - done 前 / serverId=0 / 非最后一条 assistant 不触发；
 * - 同一 localId:serverId 只触发一次；
 * - WS 上下文不匹配必须忽略；
 * - REST + WS 同 id 去重，已 ACCEPTED 不被 ACTIVE 回滚；
 * - 展示文案不裸露 EASY/MEDIUM/HARD。
 */

import { describe, expect, it, vi } from 'vitest'

vi.mock('../recommendation.api', () => ({
  fetchChatRecommendations: vi.fn(),
}))

import { fetchChatRecommendations } from '../recommendation.api'
import {
  __resetCoachForTest,
  acceptRecommendationEvent,
  attachCoachRealtime,
  coachCanRotate,
  coachContextId,
  coachItems,
  coachRotation,
  coachSpotlight,
  difficultyLabel,
  extractStudyPlanTask,
  formatDueText,
  mergeChatRecommendations,
  questionTypeLabel,
  recommendationTypeLabel,
  rotateCoachBatch,
  shouldTriggerRecommendation,
} from '../chatCoach'
import type { ChatRecommendation, RecommendationUpdatedMessage, StudyPlanUpdatedMessage } from '../recommendation.types'
import type { ChatPort, ServerMessage } from '../types'

function recommendation(id: number, overrides: Partial<ChatRecommendation> = {}): ChatRecommendation {
  return {
    id,
    scene: 'CHAT',
    contextType: 'MESSAGE',
    contextId: 1001,
    type: 'QUESTION',
    title: `推荐 ${id}`,
    reason: '你刚问了全概率公式的分类条件',
    reasonTags: ['条件混淆'],
    actionType: 'CREATE_TASK',
    actionLabel: '加入今日计划',
    actionPath: null,
    score: 0.8,
    estimatedMinutes: 8,
    subject: '数学',
    knowledgePoint: { id: 5, code: 'KP_MATH1_PROB_005', name: '全概率公式' },
    question: {
      id: 101,
      stemPreview: '下列事件组是否构成完备事件组？',
      type: 'TRUE_FALSE',
      difficulty: 'EASY',
      estimatedMinutes: 8,
    },
    suggestedDueAt: '2026-11-29T21:30:00+08:00',
    status: 'ACTIVE',
    acceptedTaskId: null,
    createdAt: '2026-11-29T19:00:00+08:00',
    expiresAt: '2026-11-29T23:00:00+08:00',
    ...overrides,
  }
}

describe('shouldTriggerRecommendation', () => {
  it('只允许最后一条 completed assistant 且 serverId > 0', () => {
    expect(shouldTriggerRecommendation({ role: 'assistant', status: 'completed', serverId: 22, localId: 'a' }, '')).toBe('a:22')
    expect(shouldTriggerRecommendation({ role: 'assistant', status: 'streaming', serverId: 22, localId: 'a' }, '')).toBe('')
    expect(shouldTriggerRecommendation({ role: 'assistant', status: 'completed', serverId: 0, localId: 'a' }, '')).toBe('')
    expect(shouldTriggerRecommendation({ role: 'user', status: 'completed', serverId: 22, localId: 'u' }, '')).toBe('')
  })

  it('同一个签名只触发一次，delta 抖动不重复请求', () => {
    expect(shouldTriggerRecommendation({ role: 'assistant', status: 'completed', serverId: 22, localId: 'a' }, 'a:22')).toBe('')
  })
})

describe('acceptRecommendationEvent', () => {
  const base: RecommendationUpdatedMessage = {
    type: 'recommendation.updated',
    data: { eventId: 'e1', scene: 'CHAT', contextType: 'MESSAGE', contextId: 1001, items: [recommendation(1)] },
  }

  it('只接受当前助手消息的 CHAT/MESSAGE 上下文', () => {
    expect(acceptRecommendationEvent(base as ServerMessage, 1001)?.map((item) => item.id)).toEqual([1])
    expect(acceptRecommendationEvent(base as ServerMessage, 9999)).toBeNull()
    expect(acceptRecommendationEvent(base as ServerMessage, null)).toBeNull()
  })

  it('接受当前助手消息上的 REALTIME_PROFILE 画像推送', () => {
    const event = {
      ...base,
      data: {
        ...base.data,
        scene: 'REALTIME_PROFILE',
        knowledgePointId: 5,
        profile: {
          masteryScore: 0.2,
          confusionScore: 0.65,
          questionCount5m: 2,
          wrongCount30m: 2,
          correctRate7d: 0.4,
          profileVersion: 3,
          lastActiveAt: '2026-12-03T10:00:00+08:00',
        },
      },
    } as unknown as ServerMessage
    expect(acceptRecommendationEvent(event, 1001)?.map((item) => item.id)).toEqual([1])
    expect(acceptRecommendationEvent(event, 9999)).toBeNull()
  })

  it('非 MESSAGE / 非 CHAT 推送不污染当前页面', () => {
    expect(
      acceptRecommendationEvent(
        { ...base, data: { ...base.data, contextType: 'TASK' } } as unknown as ServerMessage,
        1001,
      ),
    ).toBeNull()
  })

  it('挂接端口后收到匹配事件，卡片立即更新（不依赖下一次 REST）', () => {
    __resetCoachForTest()
    coachContextId.value = 1001
    coachItems.value = [recommendation(1)]
    const handlers: Array<(message: ServerMessage) => void> = []
    const port = { connect: (handler: (message: ServerMessage) => void) => { handlers.push(handler) } } as unknown as ChatPort

    attachCoachRealtime(port)
    handlers[0]({
      ...base,
      data: { ...base.data, items: [recommendation(1), recommendation(2)] },
    } as ServerMessage)

    expect(new Set(coachItems.value.map((item) => item.id))).toEqual(new Set([1, 2]))
  })
})

describe('mergeChatRecommendations', () => {
  it('按 id 去重，后到的较新字段覆盖', () => {
    const merged = mergeChatRecommendations(
      [recommendation(1, { score: 0.6 }), recommendation(2, { score: 0.9 })],
      [recommendation(1, { score: 0.95, title: '新的标题' }), recommendation(3)],
    )
    expect(merged.map((item) => item.id)).toEqual([1, 2, 3])
    expect(merged[0].title).toBe('新的标题')
  })

  it('已 ACCEPTED 的推荐不会被 WS 的 ACTIVE 覆盖', () => {
    const merged = mergeChatRecommendations(
      [recommendation(1, { status: 'ACCEPTED', acceptedTaskId: 901 })],
      [recommendation(1, { status: 'ACTIVE', acceptedTaskId: null })],
    )
    expect(merged[0].status).toBe('ACCEPTED')
    expect(merged[0].acceptedTaskId).toBe(901)
  })

  it('DISMISSED 不再出现在列表里', () => {
    expect(mergeChatRecommendations([], [recommendation(1, { status: 'DISMISSED' })])).toEqual([])
  })
})

describe('study-plan.updated', () => {
  it('只取合法任务，非法负载返回 null', () => {
    const message = {
      type: 'study-plan.updated',
      data: {
        eventId: 'e1',
        taskId: 901,
        reason: 'RECOMMENDATION_ACCEPTED',
        task: {
          id: 901,
          title: '完成 1 道全概率公式判断题',
          subject: '数学',
          knowledgePoint: '全概率公式',
          estimatedMinutes: 8,
          dueAt: '2026-11-29T21:30:00+08:00',
          status: 'TODO',
          overdue: false,
          priority: 90,
          version: 0,
          sourceType: 'RECOMMENDATION',
        },
      },
    } as StudyPlanUpdatedMessage
    expect(extractStudyPlanTask(message as ServerMessage)?.taskId).toBe(901)
    expect(extractStudyPlanTask({ type: 'study-plan.updated', data: { taskId: 1 } } as unknown as ServerMessage)).toBeNull()
  })
})

describe('展示文案', () => {
  it('类型、题型、难度都不裸露后端枚举', () => {
    expect(recommendationTypeLabel('QUESTION')).toBe('巩固练习')
    expect(recommendationTypeLabel('KNOWLEDGE_POINT')).toBe('知识补充')
    expect(questionTypeLabel('TRUE_FALSE')).toBe('概念判断')
    expect(difficultyLabel('EASY')).toBe('基础')
    expect(difficultyLabel('MEDIUM')).toBe('中等')
    expect(difficultyLabel('HARD')).toBe('提高')
  })

  it('截止文案带今天/明天，空值不展示', () => {
    expect(formatDueText('')).toBe('')
    expect(formatDueText('2026-11-29T21:30:00+08:00')).toContain('21:30')
  })
})

describe('study-plan.updated 任务归一化', () => {
  it('把对象形式的 knowledgePoint 归一化为名称，学习计划不渲染 JSON', () => {
    const message = {
      type: 'study-plan.updated',
      data: {
        eventId: 'evt-1',
        taskId: 13,
        reason: 'RECOMMENDATION_ACCEPTED',
        task: {
          id: 13,
          title: '全概率公式与贝叶斯公式 · 完备事件组',
          subject: '数学一',
          knowledgePoint: { id: 48, code: 'KP_MATH1_PROB_003', name: '全概率公式与贝叶斯公式' },
          estimatedMinutes: 8,
          dueAt: '2026-11-30T17:40:39+08:00',
          status: 'TODO',
          overdue: false,
          priority: 90,
          version: 0,
        },
      },
    } as unknown as ServerMessage

    const payload = extractStudyPlanTask(message)
    expect(payload?.task.knowledgePoint).toBe('全概率公式与贝叶斯公式')
  })
})

describe('换一批', () => {
  it('点换一批重新请求后端，并用返回的 3 道新题替换', async () => {
    __resetCoachForTest()
    coachContextId.value = 1001
    coachItems.value = [recommendation(1), recommendation(2), recommendation(3)]
    expect(coachSpotlight.value?.id).toBe(1)
    expect(coachCanRotate.value).toBe(true)

    const fresh = [recommendation(4), recommendation(5), recommendation(6)]
    vi.mocked(fetchChatRecommendations).mockResolvedValue({
      items: fresh,
      generatedAt: '2026-11-29T23:00:00+08:00',
    })

    await rotateCoachBatch()
    expect(fetchChatRecommendations).toHaveBeenLastCalledWith(1001, 5, true)
    expect(new Set(coachItems.value.map((item) => item.id))).toEqual(new Set([4, 5, 6]))
    expect([4, 5, 6]).toContain(coachSpotlight.value?.id)
    expect(coachRotation.value).toBe(0)
  })

  it('没有当前提问上下文时，换一批不发请求', async () => {
    __resetCoachForTest()
    coachItems.value = [recommendation(1), recommendation(2)]
    vi.mocked(fetchChatRecommendations).mockClear()

    await rotateCoachBatch()
    expect(fetchChatRecommendations).not.toHaveBeenCalled()
  })
})
