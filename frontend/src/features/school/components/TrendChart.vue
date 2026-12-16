<template>
  <div class="trend-chart">
    <div ref="containerRef" class="trend-chart__canvas" :style="{ height: `${height}px` }"></div>
    <p v-if="noAnyData" class="trend-chart__empty">
      这个专业还没有可用的分数数据，补齐近三年复试线后才会出现趋势
    </p>
    <p v-else-if="singleYearNote" class="trend-chart__empty">
      {{ singleYearNote }}
    </p>
    <p v-else-if="hasNoLine" class="trend-chart__empty">
      这个专业还没有可用的院线数据，图里只有国家线；补齐院线后才会出现院线走势
    </p>
  </div>
</template>

<script setup lang="ts">
/**
 * 近三年分数线趋势图（ECharts 折线，按成员丁手册复用现有 ECharts 风格）。
 *
 * 只画「院线」和「国家线」两条，缺数据的年份用 null 断点，绝不插值——
 * 断点比一条看似连续的假曲线更诚实，答辩时也解释得清。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsOption } from 'echarts'
import type { TrendPoint } from '../types'

echarts.use([LineChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])

const props = withDefaults(defineProps<{ points: TrendPoint[]; height?: number }>(), {
  height: 280,
})

const containerRef = ref<HTMLDivElement | null>(null)
let chart: ReturnType<typeof echarts.init> | null = null
let observer: ResizeObserver | null = null

const hasNoLine = computed(
  () => props.points.length > 0 && props.points.every((p) => p.retestLine === null),
)

/** 真正有数据的年份（院线或国家线任一有值）；只有一年就别让人误读成「分数持平」 */
const yearsWithData = computed(() =>
  props.points.filter((p) => p.retestLine !== null || p.nationalLine !== null),
)

/** 三年里一个分数都没有 */
const noAnyData = computed(() => props.points.length > 0 && yearsWithData.value.length === 0)

const singleYearNote = computed(() => {
  if (yearsWithData.value.length !== 1) return ''
  const only = yearsWithData.value[0].year
  const missing = props.points
    .filter((p) => p.year !== only)
    .map((p) => `${p.year}`)
    .join('、')
  const missingText = missing ? `${missing} 年暂未收录` : '其余年份暂未收录'
  return `当前只收录到 ${only} 年数据，${missingText}；单点不连成趋势线，避免看起来像分数持平。`
})

function buildOption(): EChartsOption {
  const years = props.points.map((p) => `${p.year}`)
  return {
    color: ['#65a86f', '#9aa9a0'],
    grid: { left: 12, right: 16, top: 40, bottom: 8, containLabel: true },
    tooltip: {
      trigger: 'axis',
      valueFormatter: (value) => (value === null || value === undefined ? '暂无' : `${value} 分`),
    },
    legend: { top: 0, right: 0, itemHeight: 8, textStyle: { color: '#526459', fontSize: 12 } },
    xAxis: {
      type: 'category',
      data: years,
      axisLine: { lineStyle: { color: '#e0e8e2' } },
      axisTick: { show: false },
      axisLabel: { color: '#617266' },
    },
    yAxis: {
      type: 'value',
      scale: true,
      splitLine: { lineStyle: { color: '#f0f4f1' } },
      axisLabel: { color: '#617266' },
    },
    series: [
      {
        name: '院线',
        type: 'line',
        smooth: false,
        connectNulls: false,
        symbolSize: 7,
        data: props.points.map((p) => p.retestLine),
        label: { show: true, position: 'top', color: '#3f6e47', fontSize: 11 },
      },
      {
        name: '国家线',
        type: 'line',
        smooth: false,
        connectNulls: false,
        symbolSize: 6,
        lineStyle: { type: 'dashed' },
        data: props.points.map((p) => p.nationalLine),
      },
    ],
  }
}

function render(): void {
  if (!containerRef.value || props.points.length === 0) return
  if (!chart) chart = echarts.init(containerRef.value)
  chart.setOption(buildOption(), { notMerge: true })
}

onMounted(() => {
  render()
  if (containerRef.value) {
    observer = new ResizeObserver(() => chart?.resize())
    observer.observe(containerRef.value)
  }
})

watch(
  () => props.points,
  () => render(),
  { deep: true },
)

onBeforeUnmount(() => {
  observer?.disconnect()
  chart?.dispose()
  chart = null
})
</script>

<style scoped>
.trend-chart {
  position: relative;
  width: 100%;
}

.trend-chart__canvas {
  width: 100%;
}

.trend-chart__empty {
  margin-top: var(--app-space-2);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}
</style>
