<template>
  <section class="landing" aria-label="搜索首页">
    <p class="landing__intro">{{ intro }}</p>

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
          v-for="subject in subjects"
          :key="subject.code"
          type="button"
          class="landing__chip"
          :class="{
            'landing__chip--active': subject.documentCount > 0,
            'landing__chip--disabled': subject.documentCount === 0,
          }"
          :disabled="subject.documentCount === 0"
          :title="
            subject.documentCount > 0
              ? `浏览${subject.name}全部资料（${subject.documentCount} 份）`
              : `${subject.name}资料尚未导入，导入后自动开放搜索`
          "
          @click="emit('selectSubject', subject.code)"
        >
          {{ subject.name }}
          <template v-if="subject.documentCount > 0">（{{ subject.documentCount }}）</template>
          <template v-else>（暂未收录）</template>
        </button>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { SearchSubjectCode, SearchSubjectOption } from './search.types'

/**
 * 搜索首页（契约 §4.1 / §5.3）
 * 无关键词时展示说明、最近搜索、热门搜索与科目入口；结果绝不放进侧边栏。
 * 科目入口是否可用由后端返回的已收录科目决定，不在前端写死 408。
 */
const props = withDefaults(
  defineProps<{
    recent?: string[]
    hot?: string[]
    subjects?: SearchSubjectOption[]
  }>(),
  { recent: () => [], hot: () => [], subjects: () => [] },
)

const intro = computed(() => {
  const available = props.subjects.filter((subject) => subject.documentCount > 0)
  if (!available.length) {
    return '搜索已发布的讲义、知识卡和练习题。知识库资料尚未导入，导入后即可按科目浏览。'
  }
  const names = available.map((subject) => subject.name).join('、')
  return `搜索已发布的讲义、知识卡和练习题。当前知识库收录的是${names}资料。`
})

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
