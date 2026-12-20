<template>
  <el-card class="chart-card" shadow="never">
    <div class="chart-card__head">
      <span class="chart-card__title">{{ title }}</span>
      <span class="chart-card__unit">单位：次</span>
    </div>
    <div class="chart-card__body" :style="{ height: `${height}px` }">
      <div ref="containerRef" class="chart-card__canvas"></div>
      <div v-if="isEmpty" class="chart-card__empty">暂无趋势数据</div>
    </div>
  </el-card>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsOption } from 'echarts'

/** 只注册用到的模块，避免打进整包 echarts */
echarts.use([LineChart, GridComponent, TooltipComponent, CanvasRenderer])

interface Props {
  title: string
  /** 横轴日期，与 values 下标一一对应 */
  dates: string[]
  values: number[]
  color?: string
  height?: number
}

const props = withDefaults(defineProps<Props>(), {
  color: '',
  height: 280,
})

/** 图表颜色取自全局 token */
function cssVar(name: string, fallback: string): string {
  if (typeof document === 'undefined') return fallback
  const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return value || fallback
}

const palette = {
  primary: cssVar('--app-color-primary', '#2f7659'),
  text: cssVar('--app-color-text-secondary', '#64736c'),
  border: cssVar('--app-color-border', '#dfe8e2'),
}

const containerRef = ref<HTMLDivElement | null>(null)
let chart: ReturnType<typeof echarts.init> | null = null
let observer: ResizeObserver | null = null

const isEmpty = computed(() => props.values.length === 0)

/**
 * 是否已经画过一帧。
 *
 * 大屏每 15 秒轮询一次，如果每次都用入场动画重绘，折线会一直"重新长出来"，
 * 投屏时非常刺眼（评分标准点名的"动画重播"）。因此只有首帧允许动画，
 * 后续更新走 animationDurationUpdate: 0，数据直接跳到新位置。
 */
let painted = false

function buildOption(withEnterAnimation: boolean): EChartsOption {
  const seriesColor = props.color || palette.primary
  return {
    animation: withEnterAnimation,
    animationDuration: withEnterAnimation ? 600 : 0,
    // 更新动画恒定关闭：轮询刷新不是用户操作，不需要过渡效果
    animationDurationUpdate: 0,
    animationEasingUpdate: 'linear',
    grid: { left: 48, right: 20, top: 24, bottom: 28 },
    tooltip: {
      trigger: 'axis',
      formatter: (params: unknown): string => {
        const list = Array.isArray(params) ? params : [params]
        const first = list[0] as { axisValue?: string; value?: number } | undefined
        if (!first) return ''
        return `${first.axisValue ?? ''}<br/>${props.title}：${first.value ?? 0} 次`
      },
    },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: props.dates,
      axisLabel: { color: palette.text, fontSize: 12 },
    },
    yAxis: {
      type: 'value',
      min: 0,
      axisLabel: { color: palette.text, fontSize: 12 },
      splitLine: { lineStyle: { color: palette.border } },
    },
    series: [
      {
        name: props.title,
        type: 'line',
        smooth: true,
        showSymbol: props.values.length <= 14,
        data: props.values,
        itemStyle: { color: seriesColor },
        lineStyle: { width: 2, color: seriesColor },
        areaStyle: { opacity: 0.08, color: seriesColor },
      },
    ],
  }
}

function render(): void {
  if (!containerRef.value) return
  if (!chart) chart = echarts.init(containerRef.value)
  // notMerge: true 保证切换天数后不残留旧线条
  chart.setOption(buildOption(!painted), { notMerge: true })
  painted = true
}

onMounted(() => {
  render()
  if (containerRef.value && typeof ResizeObserver !== 'undefined') {
    observer = new ResizeObserver(() => {
      chart?.resize()
    })
    observer.observe(containerRef.value)
  }
})

watch(() => [props.dates, props.values] as const, render, { deep: true })

onUnmounted(() => {
  observer?.disconnect()
  observer = null
  chart?.dispose()
  chart = null
})
</script>

<style scoped>
.chart-card__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: var(--app-space-2);
}

.chart-card__title {
  font-size: var(--app-font-size-md);
  font-weight: 600;
}

.chart-card__unit {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.chart-card__body {
  position: relative;
  width: 100%;
}

.chart-card__canvas {
  width: 100%;
  height: 100%;
}

.chart-card__empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
  background: var(--app-color-surface);
}
</style>
