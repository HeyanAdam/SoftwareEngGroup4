<template>
  <ul class="strip" aria-label="最近七天打卡">
    <li
      v-for="day in normalized"
      :key="day.date"
      class="strip__day"
      :class="{ 'strip__day--done': day.checkedIn, 'strip__day--today': day.today }"
      :title="`${day.date}${day.checkedIn ? ` 学习 ${day.studyMinutes} 分钟` : ' 未打卡'}`"
    >
      <span class="strip__dot" aria-hidden="true"></span>
      <span class="strip__label">{{ day.label }}</span>
    </li>
  </ul>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { CheckinDay } from '../types'

/** 最近七天条带：只表达「有没有打卡」，不在这里放统计 */
interface Props {
  days: CheckinDay[]
}

const props = defineProps<Props>()

const WEEK_LABELS = ['日', '一', '二', '三', '四', '五', '六']

const normalized = computed(() => {
  const today = new Date().toISOString().slice(0, 10)
  return props.days.map((day) => {
    const date = new Date(`${day.date}T00:00:00`)
    const label = Number.isNaN(date.getTime()) ? '' : WEEK_LABELS[date.getDay()]
    return { ...day, label: day.date === today ? '今' : label, today: day.date === today }
  })
})
</script>

<style scoped>
.strip {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.strip__day {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 6px 0;
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
}

.strip__dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  border: 1px solid var(--el-border-color);
  background: #fff;
}

.strip__day--done .strip__dot {
  border-color: var(--el-color-success);
  background: var(--el-color-success);
}

.strip__label {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

.strip__day--today .strip__label {
  font-weight: 600;
  color: var(--el-color-primary);
}

.strip__day--today {
  outline: 1px dashed var(--el-color-primary-light-5);
}
</style>