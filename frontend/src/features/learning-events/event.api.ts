import { post } from '../../shared/api/request'
import type {
  LearningEventBatchResult,
  LearningEventTransport,
} from './event.types'

export const LEARNING_EVENTS_API_PATH = '/learning-events/batch'
export const LEARNING_EVENTS_BEACON_PATH = '/api/v1/learning-events/batch'

export const learningEventTransport: LearningEventTransport = {
  send(payload, options = {}) {
    const config = {
      timeout: 10_000,
      keepalive: options.keepalive === true,
    } as NonNullable<Parameters<typeof post>[2]> & { keepalive: boolean }
    return post<LearningEventBatchResult>(LEARNING_EVENTS_API_PATH, payload, config)
  },
}
