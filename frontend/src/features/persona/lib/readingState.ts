/**
 * 「正在朗读哪条消息」的全局状态
 *
 * 放在模块里而不是组件里，是因为「同一时间只允许一条消息朗读」这条规则
 * 需要跨消息实例共享；每条消息自己管自己就会出现两段声音重叠。
 */

import { ref } from 'vue'

export const readingLocalId = ref<string | null>(null)

export function isReading(localId: string): boolean {
  return readingLocalId.value === localId
}

export function markReading(localId: string | null): void {
  readingLocalId.value = localId
}