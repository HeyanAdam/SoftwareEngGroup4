<template>
  <el-card class="kpi" :class="`kpi--${tone}`" shadow="never">
    <div class="kpi__title">
      <span class="kpi__dot" aria-hidden="true" />
      {{ title }}
    </div>
    <div class="kpi__value">{{ value }}</div>
    <div v-if="hint" class="kpi__hint">{{ hint }}</div>
  </el-card>
</template>

<script setup lang="ts">
/** 单个 KPI 统计卡片，只负责展示 */
interface Props {
  title: string
  value: string | number
  hint?: string
  tone?: 'primary' | 'success' | 'warning' | 'danger'
}

withDefaults(defineProps<Props>(), {
  hint: '',
  tone: 'primary',
})
</script>

<style scoped>
.kpi {
  border-radius: var(--app-radius-lg);
}

.kpi__title {
  display: flex;
  align-items: center;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

/* 语义色只做小圆点提示 */
.kpi__dot {
  width: 6px;
  height: 6px;
  margin-right: var(--app-space-2);
  border-radius: 50%;
  background: var(--el-color-primary);
}

.kpi--success .kpi__dot {
  background: var(--el-color-success);
}

.kpi--warning .kpi__dot {
  background: var(--el-color-warning);
}

.kpi--danger .kpi__dot {
  background: var(--el-color-danger);
}

.kpi__value {
  margin-top: var(--app-space-1);
  font-size: var(--app-font-size-xl);
  font-weight: 600;
  line-height: var(--app-line-height-tight);
  color: var(--app-color-text);
}

.kpi__hint {
  margin-top: var(--app-space-1);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}
</style>
