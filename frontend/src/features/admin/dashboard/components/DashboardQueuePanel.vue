<template>
  <el-card class="panel" shadow="never">
    <div class="panel__head">
      <span class="panel__title">消息队列 / Outbox</span>
      <span v-if="hasAlarm" class="panel__alarm">存在异常指标</span>
    </div>

    <div class="panel__rows">
      <div v-for="row in rows" :key="row.key" class="panel__row">
        <span class="panel__label">{{ row.label }}</span>
        <span class="panel__value">
          <el-tag :type="row.tagType" size="small" :effect="row.level === 'normal' ? 'plain' : 'dark'">
            {{ row.value }}
          </el-tag>
          <el-button
            v-if="row.replayKey && canReplay"
            link
            type="danger"
            :loading="replayingKey === row.replayKey"
            @click="$emit('replay', row.replayKey)"
          >
            重放
          </el-button>
        </span>
      </div>
    </div>

    <div class="panel__tips">
      规则：0 正常（绿）｜1–10 积压（黄）｜&gt;10 或死信 / 投递失败（红）
    </div>
  </el-card>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { DashboardQueue, DashboardSystem } from '../types'

interface Props {
  system: DashboardSystem
  replayingKey?: string
  canReplay?: boolean
}

const props = defineProps<Props>()
defineEmits<{ replay: [queueKey: string] }>()

type Level = 'normal' | 'warning' | 'danger'

interface Row {
  key: string
  label: string
  value: number
  level: Level
  tagType: 'success' | 'warning' | 'danger'
  replayKey?: string
}

const TAG_TYPE: Record<Level, 'success' | 'warning' | 'danger'> = {
  normal: 'success',
  warning: 'warning',
  danger: 'danger',
}

/** 普通计数：0 正常，1–10 积压，>10 严重 */
function backlogLevel(value: number, dangerAbove: number): Level {
  if (value <= 0) return 'normal'
  if (value <= dangerAbove) return 'warning'
  return 'danger'
}

const rows = computed<Row[]>(() => {
  const { system } = props
  const build = (
    key: string,
    label: string,
    value: number,
    level: Level,
    replayKey?: string,
  ): Row => ({
    key,
    label,
    value,
    level,
    tagType: TAG_TYPE[level],
    replayKey,
  })

  const queues: DashboardQueue[] = system.queues?.length
    ? system.queues
    : [{
        key: 'doc-parse',
        label: '文档解析',
        mainQueue: 'kaoyan.doc.parse.queue',
        dlqQueue: 'kaoyan.doc.parse.dlq',
        ready: system.docParseReady,
        consumers: system.docParseConsumers,
        deadLetters: system.docParseDlq,
      }]

  const queueRows = queues.flatMap((queue) => [
    build(
      `${queue.key}-ready`,
      `${queue.label} · 就绪消息`,
      queue.ready,
      backlogLevel(queue.ready, 10),
    ),
    build(
      `${queue.key}-consumers`,
      `${queue.label} · 在线消费者`,
      queue.consumers,
      queue.consumers <= 0 ? 'warning' : 'normal',
    ),
    build(
      `${queue.key}-dlq`,
      `${queue.label} · 死信`,
      queue.deadLetters,
      queue.deadLetters > 0 ? 'danger' : 'normal',
      queue.deadLetters > 0 ? queue.key : undefined,
    ),
  ])

  return [
    ...queueRows,
    // Outbox 待投递
    build('pending', 'Outbox 待投递', system.outboxPending, backlogLevel(system.outboxPending, 10)),
    // Outbox 失败只要非 0 就是红色
    build('failed', 'Outbox 失败数', system.outboxFailed, system.outboxFailed > 0 ? 'danger' : 'normal'),
  ]
})

const hasAlarm = computed(() => rows.value.some((row) => row.level === 'danger'))
</script>

<style scoped>
.panel__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 8px;
}

.panel__title {
  font-size: 15px;
  font-weight: 600;
}

.panel__alarm {
  font-size: 12px;
  font-weight: 600;
  color: var(--el-color-danger);
}

.panel__rows {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.panel__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 8px;
  border-bottom: 1px dashed var(--el-border-color-lighter);
}

.panel__row:last-child {
  border-bottom: none;
  padding-bottom: 0;
}

.panel__label {
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.panel__value {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.panel__tips {
  margin-top: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
