<template>
  <div class="dimension-radar">
    <div ref="containerRef" class="dimension-radar__canvas"></div>
    <ul class="dimension-radar__legend">
      <li v-for="item in items" :key="item.key">
        <span class="dimension-radar__label">{{ item.label }}</span>
        <el-progress
          class="dimension-radar__bar"
          :percentage="clampPercent(item.value)"
          :stroke-width="8"
          :show-text="false"
        />
        <span class="dimension-radar__value">{{ item.value.toFixed(2) }}</span>
      </li>
    </ul>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import { RadarChart } from 'echarts/charts'
import { TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsOption } from 'echarts'
import type { InterviewDimensions } from '../types'

/** 只注册雷达图用到的模块，跟随 DashboardTrendChart 的按需引入方式 */
echarts.use([RadarChart, TooltipComponent, CanvasRenderer])

const props = withDefaults(
  defineProps<{
    dimensions: InterviewDimensions
    /** 单维满分，用于归一化雷达轴 */
    max?: number
  }>(),
  { max: 100 },
)

/** 图表颜色取自全局 token（与 DashboardTrendChart 相同做法） */
function cssVar(name: string, fallback: string): string {
  if (typeof document === 'undefined') return fallback
  const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return value || fallback
}

const items = computed(() => [
  { key: 'logic', label: '逻辑', value: Number(props.dimensions?.logic ?? 0) },
  { key: 'completeness', label: '完整性', value: Number(props.dimensions?.completeness ?? 0) },
  { key: 'expression', label: '表达', value: Number(props.dimensions?.expression ?? 0) },
  { key: 'professional', label: '专业性', value: Number(props.dimensions?.professional ?? 0) },
])

function clampPercent(value: number): number {
  if (!Number.isFinite(value)) return 0
  return Math.min(100, Math.max(0, Math.round((value / Math.max(1, props.max)) * 100)))
}

const containerRef = ref<HTMLDivElement | null>(null)
let chart: ReturnType<typeof echarts.init> | null = null
let observer: ResizeObserver | null = null

function buildOption(): EChartsOption {
  const primary = cssVar('--app-color-primary', '#65a86f')
  const text = cssVar('--app-color-text-secondary', '#526459')
  const border = cssVar('--app-color-border', '#e0e8e2')
  return {
    tooltip: { trigger: 'item' },
    radar: {
      indicator: items.value.map((item) => ({ name: item.label, max: props.max })),
      radius: '68%',
      axisName: { color: text, fontSize: 12 },
      splitLine: { lineStyle: { color: border } },
      splitArea: { show: false },
      axisLine: { lineStyle: { color: border } },
    },
    series: [
      {
        type: 'radar',
        data: [
          {
            value: items.value.map((item) => item.value),
            name: '四维得分',
            itemStyle: { color: primary },
            lineStyle: { width: 2, color: primary },
            areaStyle: { opacity: 0.12, color: primary },
          },
        ],
      },
    ],
  }
}

function render(): void {
  if (!containerRef.value) return
  if (!chart) chart = echarts.init(containerRef.value)
  chart.setOption(buildOption(), { notMerge: true })
}

onMounted(() => {
  render()
  if (containerRef.value && typeof ResizeObserver !== 'undefined') {
    observer = new ResizeObserver(() => chart?.resize())
    observer.observe(containerRef.value)
  }
})

watch(() => props.dimensions, render, { deep: true })

onUnmounted(() => {
  observer?.disconnect()
  observer = null
  chart?.dispose()
  chart = null
})
</script>

<style scoped>
.dimension-radar {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-4);
  align-items: center;
}

.dimension-radar__canvas {
  flex: 1 1 260px;
  min-width: 240px;
  height: 260px;
}

.dimension-radar__legend {
  display: flex;
  flex: 1 1 240px;
  flex-direction: column;
  gap: var(--app-space-3);
  margin: 0;
  padding: 0;
  list-style: none;
  min-width: 220px;
}

.dimension-radar__legend li {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

.dimension-radar__label {
  flex: 0 0 52px;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.dimension-radar__bar {
  flex: 1;
}

.dimension-radar__value {
  flex: 0 0 48px;
  text-align: right;
  font-size: var(--app-font-size-sm);
  font-weight: 600;
  color: var(--app-color-text);
}
</style>
