<template>
  <div class="rec-sec" :class="{ 'rec-sec--accepted': phase === 'ACCEPTED' }" data-test="recommendation-secondary">
    <button type="button" class="rec-sec__summary" :aria-expanded="expanded" @click="expanded = !expanded">
      <span class="rec-sec__tag">{{ typeLabel }}</span>
      <span class="rec-sec__title">{{ item.title }}</span>
      <span class="rec-sec__chevron" :class="{ 'rec-sec__chevron--open': expanded }">⌄</span>
    </button>

    <div v-if="expanded" class="rec-sec__body">
      <p class="rec-sec__reason">{{ item.reason }}</p>
      <div v-if="phase === 'ACCEPTED'" class="rec-sec__accepted">
        <span>✓ 已加入今日计划</span>
        <el-button v-if="item.question" link type="primary" size="small" @click="emit('practice', item)">
          开始练习
        </el-button>
      </div>
      <div v-else class="rec-sec__actions">
        <el-button
          size="small"
          type="primary"
          plain
          :loading="phase === 'ACCEPTING'"
          :disabled="!canUpdate || phase === 'DISMISSING'"
          @click="emit('accept', item)"
        >
          加入计划
        </el-button>
        <el-button
          link
          size="small"
          :disabled="!canUpdate || phase === 'ACCEPTING'"
          @click="emit('dismiss', item)"
        >
          暂不需要
        </el-button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import type { ChatRecommendation, CoachItemPhase } from '../recommendation.types'
import { recommendationTypeLabel } from '../chatCoach'

interface Props {
  item: ChatRecommendation
  phase: CoachItemPhase
  canUpdate: boolean
}

const props = defineProps<Props>()
const emit = defineEmits<{
  accept: [item: ChatRecommendation]
  dismiss: [item: ChatRecommendation]
  practice: [item: ChatRecommendation]
}>()

const expanded = ref(false)
const typeLabel = computed(() => recommendationTypeLabel(props.item.type))
</script>

<style scoped>
.rec-sec {
  overflow: hidden;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  background: #fff;
}

.rec-sec--accepted {
  border-color: #c8ead9;
  background: #f6fdf9;
}

.rec-sec__summary {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 9px 10px;
  border: 0;
  font: inherit;
  text-align: left;
  cursor: pointer;
  background: transparent;
}

.rec-sec__tag {
  flex: none;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 17px;
  color: #2b5f97;
  background: #eef5ff;
}

.rec-sec__title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-primary);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rec-sec__chevron {
  flex: none;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  transition: transform 160ms ease;
}

.rec-sec__chevron--open {
  transform: rotate(180deg);
}

.rec-sec__body {
  padding: 0 10px 10px;
}

.rec-sec__reason {
  display: -webkit-box;
  margin: 0 0 8px;
  overflow: hidden;
  font-size: 11px;
  line-height: 1.6;
  color: var(--el-text-color-regular);
  -webkit-line-clamp: 3;
  line-clamp: 3;
  -webkit-box-orient: vertical;
}

.rec-sec__actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.rec-sec__accepted {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  font-size: 11px;
  color: #2f8b64;
}

@media (prefers-reduced-motion: reduce) {
  .rec-sec__chevron {
    transition: none;
  }
}
</style>
