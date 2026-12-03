<script setup lang="ts">
/** 状态标签：处理状态与发布状态共用，文案与色系统一取自 lib/status.ts */
import AppStatusTag from '../../../../shared/components/AppStatusTag.vue'
import {
  DOC_STATUS_META,
  PUBLISH_STATUS_LABEL,
  PUBLISH_STATUS_TONE,
} from '../lib/status'
import type { DocProcessStatus, PublishStatus } from '../types'

const props = withDefaults(
  defineProps<{
    status: DocProcessStatus | PublishStatus
    mode?: 'process' | 'publish'
  }>(),
  { mode: 'process' },
)

function label(): string {
  if (props.mode === 'publish') {
    return PUBLISH_STATUS_LABEL[props.status as PublishStatus] ?? props.status
  }
  return DOC_STATUS_META[props.status as DocProcessStatus]?.label ?? props.status
}

function tone(): 'info' | 'warning' | 'success' | 'danger' {
  if (props.mode === 'publish') {
    return PUBLISH_STATUS_TONE[props.status as PublishStatus] ?? 'info'
  }
  return DOC_STATUS_META[props.status as DocProcessStatus]?.tone ?? 'info'
}
</script>

<template>
  <AppStatusTag :type="tone()" class="document-status-tag">{{ label() }}</AppStatusTag>
</template>

<style scoped>
.document-status-tag {
  white-space: nowrap;
}
</style>
