<template>
  <div class="coach-empty" data-test="coach-empty">
    <div class="coach-empty__icon" aria-hidden="true">✦</div>
    <p class="coach-empty__title">{{ title }}</p>
    <p class="coach-empty__hint">{{ hint }}</p>
  </div>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    title?: string
    hint?: string
  }>(),
  {
    title: '这次问题暂不需要额外练习',
    hint: '继续提问即可，我会根据新的问题再给建议。',
  },
)
</script>

<style scoped>
.coach-empty {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
  padding: 18px 16px;
  border: 1px dashed var(--el-border-color-lighter);
  border-radius: 16px;
  background: var(--el-fill-color-lighter);
}

.coach-empty__icon {
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  font-size: 15px;
  color: var(--app-color-primary-strong);
  background: linear-gradient(145deg, #e6f2d9, #f7fcef);
}

.coach-empty__title {
  margin: 2px 0 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.coach-empty__hint {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}
</style>
