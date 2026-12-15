<template>
  <div class="mastery-radar">
    <div ref="containerRef" class="mastery-radar__canvas" :style="{ height: `${height}px` }"></div>
    <div v-if="isEmpty" class="mastery-radar__empty">暂无足够的掌握度数据</div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import { RadarChart } from 'echarts/charts'
import { LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsOption } from 'echarts'
import type { KnowledgeStateItem } from '../types'

echarts.use([RadarChart, TooltipComponent, LegendComponent, CanvasRenderer])

interface Props {
  items: KnowledgeStateItem[]
  height?: number
}
const props = withDefaults(defineProps<Props>(), { height: 320 })

/** 没有可用数据时不画图，避免全 0 假雷达（手册 §6.2 / 排错 §9.1） */
const chartItems = computed(() => props.items.filter((i) => typeof i.masteryScore === 'number'))
const isEmpty = computed(() => chartItems.value.length === 0)

const containerRef = ref<HTMLDivElement | null>(null)
let chart: ReturnType<typeof echarts.init> | null = null
let observer: ResizeObserver | null = null

function buildOption(): EChartsOption {
  // 雷达图最多展示 6 项薄弱点，按掌握度升序（最薄弱优先）
  const shown = [...chartItems.value].sort((a, b) => a.masteryScore - b.masteryScore).slice(0, 6)
  return {
    tooltip: { trigger: 'item' },
    radar: {
      indicator: shown.map((i) => ({ name: i.name, max: 1 })),
      radius: '65%',
    },
    series: [
      {
        type: 'radar',
        data: [
          {
            value: shown.map((i) => i.masteryScore),
            name: '掌握度',
            areaStyle: { opacity: 0.2 },
          },
        ],
      },
    ],
  }
}

function render(): void {
  if (isEmpty.value || !containerRef.value) return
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

watch(() => props.items, render, { deep: true })

onUnmounted(() => {
  observer?.disconnect()
  observer = null
  chart?.dispose()
  chart = null
})
</script>

<style scoped>
.mastery-radar {
  position: relative;
  width: 100%;
}
.mastery-radar__canvas {
  width: 100%;
}
.mastery-radar__empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-sm);
}
</style>
