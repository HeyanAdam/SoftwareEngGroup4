export type ClientLearningEventType =
  | 'SEARCH_SUBMITTED'
  | 'DOCUMENT_VIEWED'
  | 'RECOMMENDATION_IMPRESSION'
  | 'RECOMMENDATION_CLICKED'
  | 'RECOMMENDATION_ACCEPTED'
  | 'RECOMMENDATION_DISMISSED'

export interface LearningEventInput {
  subjectCode?: string | null
  knowledgePointId?: number | null
  resourceType?: string | null
  resourceId?: number | null
  durationMs?: number | null
  metadata?: Record<string, unknown>
}

export interface LearningEventPayload extends LearningEventInput {
  eventId: string
  eventType: ClientLearningEventType
  occurredAt: string
  metadata: Record<string, unknown>
}

export interface LearningEventBatchRequest {
  sessionId: string
  events: LearningEventPayload[]
}

export interface LearningEventBatchResult {
  accepted: number
  duplicated: number
}

export interface LearningEventTransport {
  send(
    payload: LearningEventBatchRequest,
    options?: { keepalive?: boolean },
  ): Promise<LearningEventBatchResult>
}

export interface TrackerOptions {
  transport?: LearningEventTransport
  flushIntervalMs?: number
  maxBatchSize?: number
  maxQueueSize?: number
  baseRetryDelayMs?: number
  maxRetryDelayMs?: number
  random?: () => number
  storage?: Storage | null
  now?: () => Date
  eventIdFactory?: () => string
  sessionIdFactory?: () => string
}
