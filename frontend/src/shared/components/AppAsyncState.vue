<template>
  <div class="app-async-state">
    <div v-if="loading" class="app-async-state__loading" aria-busy="true" aria-live="polite">
      <el-skeleton :rows="loadingRows" animated />
    </div>

    <AppErrorState v-else-if="error" :message="error" @retry="emit('retry')" />

    <AppEmptyState
      v-else-if="empty"
      :title="emptyTitle"
      :description="emptyDescription"
      :compact="compact"
    >
      <template v-if="$slots['empty-actions']" #actions>
        <slot name="empty-actions" />
      </template>
    </AppEmptyState>

    <slot v-else />
  </div>
</template>

<script setup lang="ts">
import AppEmptyState from './AppEmptyState.vue'
import AppErrorState from './AppErrorState.vue'

withDefaults(
  defineProps<{
    loading?: boolean
    /** 错误提示文本，空串表示无错误 */
    error?: string
    empty?: boolean
    loadingRows?: number
    emptyTitle?: string
    emptyDescription?: string
    compact?: boolean
  }>(),
  {
    loading: false,
    error: '',
    empty: false,
    loadingRows: 4,
    emptyTitle: '暂无数据',
    emptyDescription: '',
    compact: false,
  },
)

const emit = defineEmits<{ retry: [] }>()
</script>

<style scoped>
.app-async-state {
  min-height: 120px;
}

.app-async-state__loading {
  padding: var(--app-space-4) 0;
}
</style>
