<template>
  <div class="coach-skeleton" :aria-label="label">
    <p class="coach-skeleton__hint">{{ label }}</p>
    <div class="coach-skeleton__card">
      <span class="coach-skeleton__bone coach-skeleton__bone--tag" />
      <span class="coach-skeleton__bone coach-skeleton__bone--title" />
      <span class="coach-skeleton__bone coach-skeleton__bone--line" />
      <span class="coach-skeleton__bone coach-skeleton__bone--short" />
      <div class="coach-skeleton__actions">
        <span class="coach-skeleton__bone coach-skeleton__bone--button" />
        <span class="coach-skeleton__bone coach-skeleton__bone--button" />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
withDefaults(defineProps<{ label?: string }>(), { label: 'AI 正在根据本次提问实时出题，约需 1 分钟…' })
</script>

<style scoped>
.coach-skeleton {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.coach-skeleton__hint {
  margin: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.coach-skeleton__card {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 14px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 16px;
  background: var(--el-fill-color-blank);
}

.coach-skeleton__bone {
  display: block;
  height: 10px;
  border-radius: 5px;
  background: linear-gradient(
    90deg,
    var(--el-fill-color-light) 25%,
    var(--el-fill-color) 37%,
    var(--el-fill-color-light) 63%
  );
  background-size: 400% 100%;
  animation: coach-shimmer 1.4s ease infinite;
}

.coach-skeleton__bone--tag {
  width: 34%;
  height: 16px;
}

.coach-skeleton__bone--title {
  width: 68%;
  height: 18px;
}

.coach-skeleton__bone--line {
  width: 92%;
}

.coach-skeleton__bone--short {
  width: 46%;
}

.coach-skeleton__actions {
  display: flex;
  gap: 8px;
  margin-top: 4px;
}

.coach-skeleton__bone--button {
  width: 96px;
  height: 28px;
}

@keyframes coach-shimmer {
  0% {
    background-position: 100% 0;
  }
  100% {
    background-position: 0 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .coach-skeleton__bone {
    animation: none;
  }
}
</style>
