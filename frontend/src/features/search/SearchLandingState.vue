<template>
  <section class="landing" aria-label="搜索首页">
    <p class="landing__intro">搜索已发布的讲义、知识卡和练习题。当前知识库收录的是数学一资料。</p>

    <div v-if="recent.length" class="landing__group">
      <div class="landing__group-head">
        <h2 class="landing__title">最近搜索</h2>
        <button type="button" class="landing__clear" @click="emit('clearRecent')">清空</button>
      </div>
      <div class="landing__chips">
        <button
          v-for="word in recent"
          :key="word"
          type="button"
          class="landing__chip"
          @click="emit('select', word)"
        >
          {{ word }}
        </button>
      </div>
    </div>

    <div class="landing__group">
      <h2 class="landing__title">热门搜索</h2>
      <div class="landing__chips">
        <button
          v-for="word in hot"
          :key="word"
          type="button"
          class="landing__chip"
          @click="emit('select', word)"
        >
          {{ word }}
        </button>
      </div>
    </div>

    <div class="landing__group">
      <h2 class="landing__title">按科目浏览</h2>
      <div class="landing__chips">
        <button
          type="button"
          class="landing__chip landing__chip--active"
          @click="emit('selectSubject', 'MATH1')"
        >
          数学一
        </button>
        <button
          type="button"
          class="landing__chip landing__chip--disabled"
          disabled
          title="408 资料尚未导入，导入后自动开放搜索"
        >
          计算机 408（暂未收录）
        </button>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import type { SearchSubjectCode } from './search.types'

/**
 * 搜索首页（契约 §4.1 / §5.3）
 * 无关键词时展示说明、最近搜索、热门搜索与科目入口；结果绝不放进侧边栏。
 */
withDefaults(
  defineProps<{
    recent?: string[]
    hot?: string[]
  }>(),
  { recent: () => [], hot: () => [] },
)

const emit = defineEmits<{
  select: [word: string]
  selectSubject: [subject: SearchSubjectCode]
  clearRecent: []
}>()
</script>

<style scoped>
.landing {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  width: 100%;
  max-width: 640px;
  margin: var(--app-space-6) auto 0;
  text-align: left;
}

.landing__intro {
  margin: 0;
  font-size: var(--app-font-size-sm);
  line-height: var(--app-line-height-base);
  color: var(--app-color-text-muted);
  text-align: center;
}

.landing__group {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.landing__group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.landing__title {
  margin: 0;
  font-size: var(--app-font-size-sm);
  font-weight: 600;
  color: var(--app-color-text-secondary);
}

.landing__clear {
  min-height: 44px;
  padding: 0 var(--app-space-2);
  border: none;
  background: none;
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
}

.landing__clear:hover {
  color: var(--app-color-primary);
}

.landing__chips {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}

.landing__chip {
  min-height: 44px;
  padding: 0 var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: var(--app-color-surface);
  color: var(--app-color-text-secondary);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
}

.landing__chip:hover:not(:disabled) {
  border-color: var(--app-color-primary);
  color: var(--app-color-primary);
}

.landing__chip--active {
  border-color: var(--app-color-primary);
  background: var(--app-color-surface-soft);
  color: var(--app-color-primary-strong);
}

.landing__chip--disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
</style>
