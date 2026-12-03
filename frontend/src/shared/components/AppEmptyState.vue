<template>
  <div class="app-empty-state" :class="{ 'app-empty-state--compact': compact }" role="status">
    <div class="app-empty-state__mark" aria-hidden="true">
      <slot name="icon">
        <span class="app-empty-state__mark-line" />
        <span class="app-empty-state__mark-line app-empty-state__mark-line--short" />
      </slot>
    </div>
    <p class="app-empty-state__title">{{ title }}</p>
    <p v-if="description" class="app-empty-state__desc">{{ description }}</p>
    <div v-if="$slots.actions" class="app-empty-state__actions">
      <slot name="actions" />
    </div>
  </div>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    title?: string
    description?: string
    /** 紧凑模式用于表格、抽屉等窄区域 */
    compact?: boolean
  }>(),
  { title: '暂无数据', description: '', compact: false },
)
</script>

<style scoped>
.app-empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--app-space-2);
  padding: var(--app-space-12) var(--app-space-6);
  text-align: center;
}

.app-empty-state--compact {
  padding: var(--app-space-8) var(--app-space-4);
}

.app-empty-state__mark {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 6px;
  width: 56px;
  height: 56px;
  margin-bottom: var(--app-space-2);
  padding: 0 12px;
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: var(--app-color-surface-soft);
}

.app-empty-state__mark-line {
  height: 3px;
  border-radius: var(--app-radius-sm);
  background: var(--app-color-text-muted);
  opacity: 0.4;
}

.app-empty-state__mark-line--short {
  width: 60%;
}

.app-empty-state__title {
  font-size: var(--app-font-size-md);
  font-weight: 600;
  color: var(--app-color-text);
}

.app-empty-state__desc {
  max-width: 360px;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
}

.app-empty-state__actions {
  display: flex;
  gap: var(--app-space-2);
  margin-top: var(--app-space-2);
}
</style>
