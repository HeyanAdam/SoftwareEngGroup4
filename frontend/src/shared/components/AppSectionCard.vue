<template>
  <section class="app-section-card" :class="{ 'app-section-card--flush': flush }">
    <header v-if="title || description || $slots.header || $slots.actions" class="app-section-card__header">
      <div class="app-section-card__heading">
        <slot name="header">
          <h2 v-if="title" class="app-section-card__title">{{ title }}</h2>
          <p v-if="description" class="app-section-card__desc">{{ description }}</p>
        </slot>
      </div>
      <div v-if="$slots.actions" class="app-section-card__actions">
        <slot name="actions" />
      </div>
    </header>
    <div class="app-section-card__body">
      <slot />
    </div>
  </section>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    title?: string
    description?: string
    /** 内容区去掉内边距，供表格等自带留白的场景使用 */
    flush?: boolean
  }>(),
  { title: '', description: '', flush: false },
)
</script>

<style scoped>
.app-section-card {
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: var(--app-gradient-surface);
  box-shadow: var(--app-shadow-card);
  transition:
    border-color var(--app-motion-fast) var(--app-ease-standard),
    box-shadow var(--app-motion-base) var(--app-ease-standard);
}

.app-section-card:hover {
  border-color: #c8dfbb;
  box-shadow: var(--app-shadow-card-hover);
}

.app-section-card__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--app-space-4);
  padding: var(--app-space-4) var(--app-space-6) 0;
}

.app-section-card__title {
  margin: 0;
  font-size: var(--app-font-size-md);
  font-weight: 600;
  color: var(--app-color-text);
}

.app-section-card__desc {
  margin-top: var(--app-space-1);
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
}

.app-section-card__actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: var(--app-space-2);
}

.app-section-card__body {
  padding: var(--app-space-4) var(--app-space-6) var(--app-space-6);
}

.app-section-card--flush .app-section-card__body {
  padding: 0;
}
</style>
