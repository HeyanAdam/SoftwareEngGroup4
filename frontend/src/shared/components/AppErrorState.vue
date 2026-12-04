<template>
  <div class="app-error-state" role="alert">
    <div class="app-error-state__mark" aria-hidden="true">!</div>
    <p class="app-error-state__title">{{ title }}</p>
    <p v-if="message" class="app-error-state__message">{{ message }}</p>
    <div class="app-error-state__actions">
      <slot name="actions">
        <el-button v-if="showRetry" type="primary" plain size="small" @click="emit('retry')">
          重试
        </el-button>
      </slot>
    </div>
  </div>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    title?: string
    message?: string
    /** 是否显示默认重试按钮 */
    showRetry?: boolean
  }>(),
  { title: '加载失败', message: '', showRetry: true },
)

const emit = defineEmits<{ retry: [] }>()
</script>

<style scoped>
.app-error-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--app-space-2);
  padding: var(--app-space-12) var(--app-space-6);
  text-align: center;
}

.app-error-state__mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 48px;
  margin-bottom: var(--app-space-2);
  border: var(--app-border-width) solid var(--app-color-danger);
  border-radius: 50%;
  color: var(--app-color-danger);
  font-size: var(--app-font-size-lg);
  font-weight: 600;
}

.app-error-state__title {
  font-size: var(--app-font-size-md);
  font-weight: 600;
  color: var(--app-color-text);
}

.app-error-state__message {
  max-width: 380px;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
  word-break: break-word;
}

.app-error-state__actions {
  margin-top: var(--app-space-2);
}
</style>
