<template>
  <header class="app-page-header" :class="`app-page-header--${size}`">
    <div class="app-page-header__text">
      <h1 class="app-page-header__title">{{ title }}</h1>
      <p v-if="description" class="app-page-header__desc">{{ description }}</p>
    </div>
    <div v-if="$slots.actions" class="app-page-header__actions">
      <slot name="actions" />
    </div>
  </header>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    title: string
    description?: string
    /** 默认页标题 20px，重点页面可用 28px */
    size?: 'md' | 'lg'
  }>(),
  { description: '', size: 'md' },
)
</script>

<style scoped>
.app-page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--app-space-4);
  margin-bottom: var(--app-space-4);
}

.app-page-header__title {
  margin: 0;
  font-weight: 600;
  line-height: var(--app-line-height-tight);
  color: var(--app-color-text);
  font-size: var(--app-font-size-lg);
}

.app-page-header--lg .app-page-header__title {
  font-size: var(--app-font-size-xl);
}

.app-page-header__desc {
  margin-top: var(--app-space-2);
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
}

.app-page-header__actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: var(--app-space-2);
}

@media (max-width: 640px) {
  .app-page-header {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
