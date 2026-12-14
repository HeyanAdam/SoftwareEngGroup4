<template>
  <section class="checkin">
    <header class="checkin__head">
      <div>
        <h3 class="checkin__title">每日打卡</h3>
        <p class="checkin__sub">
          {{ data.todayCheckedIn ? '今日已打卡' : '今日还未打卡' }}
          · 本周 {{ data.weekCheckinCount }} 次 · 连续 {{ data.currentStreakDays }} 天
        </p>
      </div>
      <el-button type="primary" plain size="small" @click="emit('open')">
        {{ data.todayCheckedIn ? '更新记录' : '完成打卡' }}
      </el-button>
    </header>

    <CheckinCalendarStrip :days="days" />

    <p v-if="tips" class="checkin__tips">{{ tips }}</p>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import CheckinCalendarStrip from './CheckinCalendarStrip.vue'
import type { CheckinDay, PersonaOverview } from '../types'

interface Props {
  data: PersonaOverview
  days: CheckinDay[]
}

const props = defineProps<Props>()
const emit = defineEmits<{ open: [] }>()

const tips = computed(() => {
  if (props.data.todayCheckedIn) return ''
  if (props.data.currentStreakDays > 0) {
    return `今天再打一次卡，连续天数就能到 ${props.data.currentStreakDays + 1} 天`
  }
  return '今天打一次卡，明天开始就算连续了'
})
</script>

<style scoped>
.checkin__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.checkin__title {
  margin: 0;
  font-size: 15px;
}

.checkin__sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.checkin__tips {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>