/**
 * AI 答疑右侧实时推荐：上下文、状态机、REST + WebSocket 合并（成员 E）
 *
 * 触发口径（指南第 6 章）：
 * - 只监听"最后一条 assistant 消息已完成且 serverId > 0"；
 * - delta 阶段不请求；历史消息加载后不逐条请求；
 * - 同一个 localId:serverId 只触发一次；
 * - 回答完成前 rail 处于 WAITING，绝不显示上一条回答的推荐。
 *
 * 数据合并：
 * - REST 是主路径，回答完成立即拉一次；
 * - WebSocket `recommendation.updated` 只接受 scene=CHAT、
 *   contextType=MESSAGE、contextId=当前助手消息 ID；
 * - 同一个推荐 ID 去重，WS 的较新状态优先。
 */

import { computed, ref } from 'vue'
import { useInsightStore } from '../../app/stores/insight'
import type { ChatPort, ServerMessage } from './types'
import {
  acceptChatRecommendation,
  dismissChatRecommendation,
  fetchChatRecommendations,
  isExpiredError,
  isForbiddenError,
} from './recommendation.api'
import type {
  ChatRecommendation,
  ChatRecommendationType,
  CoachItemPhase,
  CoachRailPhase,
  RecommendationUpdatedMessage,
  StudyPlanUpdatedMessage,
  SubmitAttemptResult,
} from './recommendation.types'
import type { StudyTask } from '../studyplan/types'
import { learningTracker } from '../learning-events/tracker'
import type { ClientLearningEventType } from '../learning-events/event.types'

export const COACH_POOL_LIMIT = 5
export const COACH_MAX_VISIBLE = 3
export const COACH_PAGE_SIZE = 3

/** 当前推荐栏绑定的助手消息 ID；上下文切换后旧请求/旧 WS 一律丢弃 */
export const coachContextId = ref<number | null>(null)
export const coachPhase = ref<CoachRailPhase>('IDLE')
export const coachItems = ref<ChatRecommendation[]>([])
export const coachAcceptingIds = ref<number[]>([])
export const coachErrorMessage = ref('')
export const coachExpired = ref(false)
export const coachPracticeItem = ref<ChatRecommendation | null>(null)
export const coachPracticeVisible = ref(false)
export const coachPracticeResult = ref<SubmitAttemptResult | null>(null)
/** 换一批：只轮换已经拿到的推荐池，不重复请求后端 */
export const coachRotation = ref(0)
export const coachPreviewItem = ref<ChatRecommendation | null>(null)
export const coachPreviewVisible = ref(false)

/** 组件级临时状态：ACCEPTING / DISMISSING / ERROR 等 */
const itemPhases = ref<Record<number, CoachItemPhase>>({})
/** 幂等键：同一推荐失败重试复用，成功后作废 */
const idempotencyKeys = new Map<number, string>()
/** 曝光去重：同一个推荐一次页面会话只上报一次 */
const impressionIds = new Set<number>()
let attachedPort: ChatPort | null = null
let requestSeq = 0
let dismissTimers: ReturnType<typeof setTimeout>[] = []

// ===== 纯函数（可单测，不依赖网络 / Pinia） =====

/**
 * 只允许最后一条 assistant 消息在 completed 且 serverId > 0 时触发。
 * 返回非空字符串代表应当触发；同一签名再次返回空，防止 watcher 抖动重复请求。
 */
export function shouldTriggerRecommendation(
  last: { role?: string; status?: string; serverId?: number; localId?: string } | undefined,
  previousSignature: string,
): string {
  if (!last || last.role !== 'assistant') return ''
  if (last.status !== 'completed' || !last.serverId) return ''
  const signature = `${last.localId ?? ''}:${last.serverId}`
  return signature === previousSignature ? '' : signature
}

/** WebSocket 推荐事件只接受当前答疑上下文，其他消息/会话一律忽略（契约 §11） */
export function acceptRecommendationEvent(
  message: ServerMessage,
  currentContextId: number | null,
): ChatRecommendation[] | null {
  if (message.type !== 'recommendation.updated') return null
  const payload = (message as RecommendationUpdatedMessage).data
  if (!payload || (payload.scene !== 'CHAT' && payload.scene !== 'REALTIME_PROFILE')) return null
  if (payload.contextType !== 'MESSAGE') return null
  if (!currentContextId || payload.contextId !== currentContextId) return null
  if (!Array.isArray(payload.items)) return null
  return payload.items
}

/**
 * WebSocket 的 task.knowledgePoint 在联调环境里可能是 {id,code,name} 对象，
 * 而 REST 任务接口返回的是字符串。边界处统一成名称，避免学习计划列表直接渲染出 JSON。
 */
export function normalizeStudyTask(task: StudyTask): StudyTask {
  const raw = (task as unknown as { knowledgePoint?: unknown }).knowledgePoint
  const knowledgePoint =
    typeof raw === 'string'
      ? raw
      : raw && typeof raw === 'object' && typeof (raw as { name?: unknown }).name === 'string'
        ? (raw as { name: string }).name
        : null
  return { ...task, knowledgePoint }
}

/** 学习计划事件：只取任务本身，是否属于今天由 Store 判断 */
export function extractStudyPlanTask(message: ServerMessage): StudyPlanUpdatedMessage['data'] | null {
  if (message.type !== 'study-plan.updated') return null
  const payload = (message as StudyPlanUpdatedMessage).data
  if (!payload || !payload.task || !payload.task.id) return null
  return { ...payload, task: normalizeStudyTask(payload.task) }
}

/**
 * 合并 REST / WS 推荐：按 id 去重，后到的状态优先；
 * 已 ACCEPTED 的推荐不能被后到的 ACTIVE 覆盖（否则按钮会重新出现）。
 */
export function mergeChatRecommendations(
  current: readonly ChatRecommendation[],
  incoming: readonly ChatRecommendation[],
): ChatRecommendation[] {
  const map = new Map<number, ChatRecommendation>()
  for (const item of current) map.set(item.id, item)
  for (const item of incoming) {
    if (!item || typeof item.id !== 'number') continue
    const previous = map.get(item.id)
    if (previous?.status === 'ACCEPTED' && item.status === 'ACTIVE') {
      map.set(item.id, {
        ...previous,
        ...item,
        status: 'ACCEPTED',
        acceptedTaskId: previous.acceptedTaskId ?? item.acceptedTaskId,
      })
      continue
    }
    map.set(item.id, previous ? { ...previous, ...item } : item)
  }
  return [...map.values()]
    .filter((item) => item.status !== 'DISMISSED')
    .sort((a, b) => {
      if (b.score !== a.score) return b.score - a.score
      return b.id - a.id
    })
}

/** 当前一屏最多 3 条：第 1 条主卡，其余折叠为次要建议；“换一批”轮换推荐池 */
export const coachActiveItems = computed(() =>
  coachItems.value.filter((item) => item.status !== 'EXPIRED'),
)
export const coachVisibleItems = computed(() => {
  const pool = coachActiveItems.value
  if (!pool.length) return []
  const start = ((coachRotation.value % pool.length) + pool.length) % pool.length
  return [...pool.slice(start), ...pool.slice(0, start)].slice(0, COACH_MAX_VISIBLE)
})
export const coachCanRotate = computed(() => coachActiveItems.value.length > 1)
export const coachSpotlight = computed<ChatRecommendation | null>(() => coachVisibleItems.value[0] ?? null)
export const coachSecondaryItems = computed(() => coachVisibleItems.value.slice(1))
export const coachHasItems = computed(() => coachVisibleItems.value.length > 0)
export const coachHeadline = computed(() => {
  const point = coachSpotlight.value?.knowledgePoint?.name
  return point ? `基于刚才关于「${point}」的提问` : '基于刚才的答疑'
})

/** 换一批：让后端针对同一条答疑重新生成 3 道新题，而不是在旧池子里轮播 */
export async function rotateCoachBatch(): Promise<void> {
  const messageId = coachContextId.value
  if (!messageId) return
  await loadCoachForMessage(messageId, { refresh: true })
}

export function itemPhase(item: ChatRecommendation): CoachItemPhase {
  return itemPhases.value[item.id] ?? (item.status === 'ACCEPTED' ? 'ACCEPTED' : 'READY')
}

export function setItemPhase(id: number, phase: CoachItemPhase): void {
  itemPhases.value = { ...itemPhases.value, [id]: phase }
}

const TYPE_LABELS: Record<ChatRecommendationType, string> = {
  QUESTION: '巩固练习',
  KNOWLEDGE_POINT: '知识补充',
  STUDY_TASK: '专项任务',
}
const DIFFICULTY_LABELS: Record<string, string> = {
  EASY: '基础',
  MEDIUM: '中等',
  HARD: '提高',
}
const QUESTION_TYPE_LABELS: Record<string, string> = {
  SINGLE_CHOICE: '单项选择',
  MULTIPLE_CHOICE: '多项选择',
  TRUE_FALSE: '概念判断',
  FILL_BLANK: '基础应用',
  SHORT_ANSWER: '综合练习',
  CALCULATION: '综合练习',
}

export function recommendationTypeLabel(type: ChatRecommendationType): string {
  return TYPE_LABELS[type] ?? '学习建议'
}
export function difficultyLabel(difficulty: string | null | undefined): string {
  if (!difficulty) return '基础'
  return DIFFICULTY_LABELS[difficulty] ?? difficulty
}
export function questionTypeLabel(type: string | null | undefined): string {
  if (!type) return '概念判断'
  return QUESTION_TYPE_LABELS[type] ?? type
}

/** 不把 EASY/MEDIUM/HARD 裸露给用户，统一成"基础 / 中等 / 提高" */
export function formatDueText(value: string | null): string {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  const time = value.match(/T(\d{2}:\d{2})/)?.[1] ?? ''
  if (!time) return ''
  const today = shanghaiDate(new Date())
  const dueDate = shanghaiDate(date)
  if (dueDate === today) return `建议今天 ${time} 前完成`
  const tomorrow = shanghaiDate(new Date(Date.now() + 24 * 60 * 60 * 1000))
  if (dueDate === tomorrow) return `建议明天 ${time} 前完成`
  return `建议 ${dueDate.slice(5).replace('-', '/')} ${time} 前完成`
}

function shanghaiDate(date: Date): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(date)
}

/** 上海时间是否已过 23:00（后端此后拒绝把任务排进当天） */
function isPastShanghaiDayEnd(date: Date): boolean {
  const clock = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Shanghai',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(date)
  const [hour, minute] = clock.split(':').map(Number)
  return hour * 60 + minute >= 23 * 60
}

function nextShanghaiDate(date: Date): string {
  return shanghaiDate(new Date(date.getTime() + 24 * 60 * 60 * 1000))
}

/** 今日计划目标日期；计划尚未加载时用上海当天，不伪造未来日期 */
export function resolveCoachTargetDate(planDate?: string | null): string {
  const now = new Date()
  const base = planDate || shanghaiDate(now)
  // 后端 23:00 后不允许再往当天排任务；此时落明日计划，避免一键采纳必然失败。
  if (base === shanghaiDate(now) && isPastShanghaiDayEnd(now)) {
    return nextShanghaiDate(now)
  }
  return base
}

function trackCoachEvent(
  type:
    | 'RECOMMENDATION_IMPRESSION'
    | 'RECOMMENDATION_CLICKED'
    | 'RECOMMENDATION_DISMISSED'
    | 'RECOMMENDATION_ACCEPTED'
    | 'EXERCISE_STARTED',
  item: ChatRecommendation,
  extra: Record<string, unknown> = {},
): void {
  try {
    const recommendationId = item.id
    const key = `kaoyan.coach.event.${type}.${recommendationId}`
    if (type === 'RECOMMENDATION_IMPRESSION') {
      if (impressionIds.has(recommendationId)) return
      impressionIds.add(recommendationId)
      if (typeof sessionStorage !== 'undefined' && sessionStorage.getItem(key)) return
      sessionStorage.setItem(key, '1')
    }
    const payload = {
      type,
      recommendationId,
      occurredAt: new Date().toISOString(),
      ...extra,
    }
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('kaoyan:coach-event', { detail: payload }))
    }
    if (type !== 'EXERCISE_STARTED') {
      learningTracker.track(type as ClientLearningEventType, {
        subjectCode: item.subject === '数学一' ? 'MATH1' : item.subject,
        knowledgePointId: item.knowledgePoint?.id ?? null,
        resourceType: 'RECOMMENDATION',
        resourceId: item.id,
        metadata: {
          recommendationId: item.id,
          questionId: item.question?.id ?? null,
          scene: item.scene,
          contextId: item.contextId,
          ...extra,
        },
      })
    }
  } catch {
    // 隐私模式 / sessionStorage 不可用不影响主流程
  }
}

/** 推荐真正上屏后上报一次曝光（横幅已渲染时调用） */
export function reportCoachImpressions(): void {
  for (const item of coachVisibleItems.value) trackCoachEvent('RECOMMENDATION_IMPRESSION', item)
}

/** 上报点击（打开练习 / 采纳前） */
export function reportCoachClick(item: ChatRecommendation): void {
  trackCoachEvent('RECOMMENDATION_CLICKED', item)
}

function clearDismissTimers(): void {
  dismissTimers.forEach((timer) => clearTimeout(timer))
  dismissTimers = []
}

function resetItemState(): void {
  itemPhases.value = {}
  coachAcceptingIds.value = []
  coachErrorMessage.value = ''
  coachExpired.value = false
  coachRotation.value = 0
  idempotencyKeys.clear()
}

/** 切换会话 / 新建提问：清空上一条回答的推荐，并回到等待状态 */
export function resetCoachForNewQuestion(): void {
  requestSeq += 1
  clearDismissTimers()
  coachContextId.value = null
  coachItems.value = []
  coachPhase.value = 'WAITING'
  resetItemState()
}

/** 切换会话后：回到未提问的空态，不拉 CONVERSATION 级推荐 */
export function resetCoachForConversation(): void {
  requestSeq += 1
  clearDismissTimers()
  coachContextId.value = null
  coachItems.value = []
  coachPhase.value = 'IDLE'
  resetItemState()
}

/** 用户开始发送/流式生成：显示等待骨架，绝不显示旧推荐 */
export function markCoachWaiting(): void {
  if (coachPhase.value === 'WAITING' && !coachItems.value.length) return
  requestSeq += 1
  coachContextId.value = null
  coachItems.value = []
  coachPhase.value = 'WAITING'
  resetItemState()
}

/**
 * 回答完成：REST 拉一次。只调用一次，不做轮询；
 * 后端异步推送若晚到，由 WebSocket 合并，不重复 GET。
 */
export async function loadCoachForMessage(
  assistantMessageId: number,
  options: { refresh?: boolean } = {},
): Promise<void> {
  if (!assistantMessageId || assistantMessageId <= 0) return
  const seq = ++requestSeq
  coachContextId.value = assistantMessageId
  coachItems.value = []
  coachPhase.value = 'LOADING'
  resetItemState()

  try {
    const result = await fetchChatRecommendations(
      assistantMessageId,
      COACH_POOL_LIMIT,
      options.refresh === true,
    )
    if (seq !== requestSeq || coachContextId.value !== assistantMessageId) return
    const merged = mergeChatRecommendations([], result.items ?? [])
    coachItems.value = merged
    coachPhase.value = merged.length ? 'READY' : 'EMPTY'
    coachRotation.value = 0
  } catch (error) {
    if (seq !== requestSeq || coachContextId.value !== assistantMessageId) return
    coachItems.value = []
    coachPhase.value = 'ERROR'
    coachErrorMessage.value = isForbiddenError(error)
      ? '没有查看学习建议的权限'
      : '暂时没能生成建议，请稍后重试'
  }
}

/** 重试当前上下文（只重试已完成的助手消息；失败不影响聊天） */
export async function retryCoach(): Promise<void> {
  if (coachContextId.value) await loadCoachForMessage(coachContextId.value)
}

/** 接受推荐：加载计划 → 幂等 accept → 插入共享 todayPlan → 卡片进入 ACCEPTED */
export async function acceptCoachRecommendation(item: ChatRecommendation): Promise<{
  ok: boolean
  message: string
}> {
  if (item.status === 'ACCEPTED') return { ok: true, message: '已加入今日计划' }
  if (coachAcceptingIds.value.includes(item.id)) return { ok: false, message: '' }

  const insight = useInsightStore()
  if (!insight.todayPlan) await insight.loadTodayStudy()
  const targetDate = resolveCoachTargetDate(insight.todayPlan?.planDate)
  if (!targetDate) return { ok: false, message: '请先加载今日学习计划后再接受推荐' }

  const key = idempotencyKeys.get(item.id) ?? createKey()
  idempotencyKeys.set(item.id, key)
  coachAcceptingIds.value = [...coachAcceptingIds.value, item.id]
  setItemPhase(item.id, 'ACCEPTING')
  trackCoachEvent('RECOMMENDATION_ACCEPTED', item, { targetDate })

  try {
    const result = await acceptChatRecommendation(item.id, targetDate, key)
    idempotencyKeys.delete(item.id)
    coachItems.value = coachItems.value.map((candidate) =>
      candidate.id === item.id
        ? {
            ...candidate,
            ...result.recommendation,
            status: 'ACCEPTED',
            acceptedTaskId: result.task.id,
          }
        : candidate,
    )
    setItemPhase(item.id, 'ACCEPTED')
    insight.applyRealtimeTask(result.task)
    const isToday = targetDate === shanghaiDate(new Date())
    return {
      ok: true,
      message: isToday ? '已加入今日计划' : '已加入明日学习计划',
    }
  } catch (error) {
    setItemPhase(item.id, 'ERROR')
    if (isExpiredError(error)) {
      coachExpired.value = true
      coachItems.value = coachItems.value.map((candidate) =>
        candidate.id === item.id ? { ...candidate, status: 'EXPIRED' } : candidate,
      )
      return { ok: false, message: '这条建议已过期，继续提问可获得新的建议' }
    }
    if (isForbiddenError(error)) return { ok: false, message: '没有操作这条建议的权限' }
    return { ok: false, message: error instanceof Error ? error.message : '接受推荐失败，请重试' }
  } finally {
    coachAcceptingIds.value = coachAcceptingIds.value.filter((id) => id !== item.id)
  }
}

/** 暂不需要：成功后 160ms 淡出；剩余建议自动顶上来（池子最多 5 条） */
export async function dismissCoachRecommendation(item: ChatRecommendation): Promise<{
  ok: boolean
  message: string
}> {
  if (coachAcceptingIds.value.includes(item.id)) return { ok: false, message: '' }
  coachAcceptingIds.value = [...coachAcceptingIds.value, item.id]
  setItemPhase(item.id, 'DISMISSING')
  try {
    await dismissChatRecommendation(item.id)
    trackCoachEvent('RECOMMENDATION_DISMISSED', item)
    const itemId = item.id
    const timer = setTimeout(() => {
      coachItems.value = coachItems.value.filter((candidate) => candidate.id !== itemId)
      if (!coachVisibleItems.value.length) coachPhase.value = 'EMPTY'
    }, 160)
    dismissTimers.push(timer)
    return { ok: true, message: '' }
  } catch (error) {
    setItemPhase(item.id, 'READY')
    if (isExpiredError(error)) return { ok: false, message: '这条建议已过期' }
    return { ok: false, message: error instanceof Error ? error.message : '操作失败，请重试' }
  } finally {
    coachAcceptingIds.value = coachAcceptingIds.value.filter((id) => id !== item.id)
  }
}

/** 题目预览：先在弹窗里看题干/题型/难度，再决定开始练习 */
export function openCoachPreview(item: ChatRecommendation): void {
  if (!item.question) return
  coachPreviewItem.value = item
  coachPreviewVisible.value = true
  trackCoachEvent('RECOMMENDATION_CLICKED', item, { questionId: item.question.id, action: 'PREVIEW' })
}

export function closeCoachPreview(): void {
  coachPreviewVisible.value = false
}

/** 点击"开始练习"：打开弹窗，保留推荐与会话上下文 */
export function openCoachPractice(item: ChatRecommendation): void {
  if (!item.question) return
  coachPreviewVisible.value = false
  coachPracticeItem.value = item
  coachPracticeResult.value = null
  coachPracticeVisible.value = true
  setItemPhase(item.id, 'PRACTICING')
  trackCoachEvent('EXERCISE_STARTED', item, { questionId: item.question.id })
}

export function closeCoachPractice(): void {
  const item = coachPracticeItem.value
  // 未提交就关闭：恢复到推荐本来的状态，不能假装已经加入计划
  if (item && itemPhase(item) === 'PRACTICING') {
    setItemPhase(item.id, item.status === 'ACCEPTED' ? 'ACCEPTED' : 'READY')
  }
  coachPracticeVisible.value = false
}

/** 提交完成：卡片进入正确/错误态，刷新学习计划和薄弱标签 */
export function completeCoachPractice(result: SubmitAttemptResult): void {
  const item = coachPracticeItem.value
  coachPracticeResult.value = result
  if (item) setItemPhase(item.id, result.correct ? 'RESULT_CORRECT' : 'RESULT_WRONG')
}

/** 关闭结果弹窗后刷新计划任务与知识点状态，但不阻塞 UI */
export async function refreshAfterPractice(): Promise<void> {
  const insight = useInsightStore()
  if (insight.todayPlan) await insight.loadTodayStudy()
}

/** 查看学习计划 */
export function studyPlanPath(): string {
  return '/study-plans'
}

/**
 * 挂接 WebSocket 推荐/计划事件。ChatPage 在设置真实 port 后调用一次。
 * 只接受当前助手消息上下文；其他上下文不污染当前页面。
 */
export function attachCoachRealtime(port: ChatPort): void {
  if (attachedPort === port) return
  attachedPort = port
  port.connect?.((message) => {
    const items = acceptRecommendationEvent(message, coachContextId.value)
    if (items) {
      coachItems.value = mergeChatRecommendations(coachItems.value, items)
      if (coachItems.value.length) {
        coachPhase.value = 'READY'
        coachErrorMessage.value = ''
      }
      return
    }
    const plan = extractStudyPlanTask(message)
    if (plan) useInsightStore().mergeRealtimeTask(plan.task)
  })
}

/** 仅测试使用 */
export function __resetCoachForTest(): void {
  requestSeq += 1
  attachedPort = null
  clearDismissTimers()
  coachContextId.value = null
  coachItems.value = []
  coachPhase.value = 'IDLE'
  coachErrorMessage.value = ''
  coachExpired.value = false
  coachPracticeVisible.value = false
  coachPracticeItem.value = null
  coachPracticeResult.value = null
  coachPreviewVisible.value = false
  coachPreviewItem.value = null
  coachRotation.value = 0
  impressionIds.clear()
  resetItemState()
}

function createKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `rec-${Date.now()}-${Math.random().toString(16).slice(2)}`
}
