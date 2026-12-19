<template>
  <el-card class="panel" shadow="never">
    <div class="panel__head">
      <span class="panel__title">系统状态</span>
    <span class="panel__hint">中间件探活 + HikariCP 连接池</span>
    </div>
    <div class="pool">
      <div class="pool__title">
        <span>HikariCP</span>
        <span v-if="system.hikariAvailable">{{ system.hikariActive ?? 0 }} / {{ system.hikariMax ?? 0 }} 活跃</span>
      </div>
      <div v-if="system.hikariAvailable" class="pool__stats">
        <span>活动 {{ system.hikariActive ?? 0 }}</span>
        <span>空闲 {{ system.hikariIdle ?? 0 }}</span>
        <span>总连接 {{ system.hikariTotal ?? 0 }}</span>
        <span>等待 {{ system.hikariWaiting ?? 0 }}</span>
      </div>
      <div v-else class="pool__empty">连接池指标暂不可用</div>
    </div>
    <div class="panel__rows">
      <div v-for="item in services" :key="item.key" class="panel__row">
        <span class="panel__label">{{ item.label }}</span>
        <el-tag :type="item.up ? 'success' : 'danger'" size="small" effect="dark">
          {{ item.up ? 'UP' : 'DOWN' }}
        </el-tag>
      </div>
    </div>
    <div v-if="downList.length" class="panel__warn">
      异常服务：{{ downList.join('、') }}
    </div>
  </el-card>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { DashboardSystem } from '../types'

interface Props {
  system: DashboardSystem
}

const props = defineProps<Props>()

/** 仅展示服务名与探活结果，不输出任何连接串、地址、账号等敏感信息 */
const services = computed(() => [
  { key: 'mysql', label: 'MySQL', up: props.system.mysql === 'UP' },
  { key: 'redis', label: 'Redis', up: props.system.redis === 'UP' },
  { key: 'rabbitmq', label: 'RabbitMQ', up: props.system.rabbitmq === 'UP' },
])

const downList = computed(() => services.value.filter((item) => !item.up).map((item) => item.label))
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

.panel__hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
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

.panel__warn {
  margin-top: 10px;
  font-size: 12px;
  color: var(--el-color-danger);
}

.pool {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--el-border-color-lighter);
}

.pool__title {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  font-weight: 600;
}

.pool__stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 6px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.pool__empty {
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
