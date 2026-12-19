<template>
  <section class="overview">
    <h3 class="overview__title">今日学习概览</h3>

    <el-alert
      v-if="error"
      class="overview__alert"
      :title="error"
      type="error"
      show-icon
      :closable="false"
    >
      <template #default>
        <el-button size="small" plain @click="emit('retry')">重试</el-button>
      </template>
    </el-alert>

    <div v-else class="overview__grid" v-loading="loading">
      <div class="overview__item">
        <span class="overview__value">{{ data.completedTaskCount }} / {{ data.todayTaskCount }}</span>
        <span class="overview__label">今日任务</span>
      </div>
      <div class="overview__item" :class="{ 'overview__item--danger': data.overdueTaskCount > 0 }">
        <span class="overview__value">{{ data.overdueTaskCount }}</span>
        <span class="overview__label">逾期任务</span>
      </div>
      <div class="overview__item">
        <span class="overview__value">{{ data.estimatedStudyMinutes }}<small> 分钟</small></span>
        <span class="overview__label">预计学习</span>
      </div>
      <div class="overview__item">
        <span class="overview__value">{{ data.currentStreakDays }}<small> 天</small></span>
        <span class="overview__label">连续打卡</span>
      </div>
    </div>

    <p v-if="!error && data.todayTaskCount === 0" class="overview__empty">
      还没有今日任务，<router-link to="/study-plans">先去学习计划添加任务</router-link>
    </p>
  </section>
</template>

<script setup lang="ts">
// [精读] 所属任务：AI 数字人（今日概览卡片）。
// [精读] 文件定位：纯展示 data: PersonaOverview 的四项指标（今日任务 完成/总数、逾期、预计学习分钟、连续打卡天数）；不自己请求，重试只 emit('retry') 由 PersonaPage 调 loadOverview(true)。
// [精读] 易混：今日任务数/预计时长由后端 PersonaOverviewService 从 StudyPlanService.today 汇总，不是前端算；逾期 >0 时卡片只标红，不在这里跳转。
import type { PersonaOverview } from '../types'

/** 四项指标，不堆更多：概览卡的目的是让人一眼看完，不是报表 */
interface Props {
  data: PersonaOverview
  loading?: boolean
  error?: string
}

withDefaults(defineProps<Props>(), { loading: false, error: '' })

const emit = defineEmits<{ retry: [] }>()
</script>

<style scoped>
.overview__title {
  margin: 0 0 10px;
  font-size: 15px;
}

.overview__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}

.overview__item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px 8px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  text-align: center;
}

.overview__item--danger {
  background: var(--el-color-danger-light-9);
}

.overview__value {
  font-size: 18px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.overview__value small {
  font-size: 12px;
  font-weight: 400;
  color: var(--el-text-color-secondary);
}

.overview__label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.overview__empty {
  margin: 10px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

@media (max-width: 768px) {
  .overview__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>