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

    <div v-if="hot.length && availableSubjects.length" class="landing__group">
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

    <div v-if="availableSubjects.length" class="landing__group">
      <h2 class="landing__title">按科目浏览</h2>
      <div class="landing__chips">
        <button
          v-for="subject in availableSubjects"
          :key="subject.code"
          type="button"
          class="landing__chip landing__chip--active"
          :title="`浏览${subject.name}全部资料（${subject.documentCount} 份）`"
          @click="emit('selectSubject', subject.code)"
        >
          {{ subject.name }}
          （{{ subject.documentCount }}）
        </button>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
// [精读] 所属任务：全文检索（搜索前落地页组件）。
// [精读] 展示内容：最近搜索（来自 localStorage 的 sa_search_recent，可清空）、热门搜索（前端常量）、按科目浏览（是否可点由 /search/subjects 返回的已发布资料数决定）。
// [精读] 易混：热门搜索只是前端静态引导词，不是真实榜单；后端不提供热门/最近联想，不会从这里下发。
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
  if (!availableSubjects.value.length) {
    return '输入关键词，查找已发布的讲义、知识卡和练习题。'
  }
  const names = availableSubjects.value.map((subject) => subject.name).join('、')
  return `搜索已发布的讲义、知识卡和练习题。当前知识库收录的是${names}资料。`
})

const availableSubjects = computed(() =>
  props.subjects.filter((subject) => subject.documentCount > 0),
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

</style>
