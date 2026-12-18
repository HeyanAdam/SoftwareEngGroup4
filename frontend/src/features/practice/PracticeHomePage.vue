<template>
  <div class="practice-home" data-persona-avoid>
    <AppPageHeader title="刷题练习" description="选择已发布题目作答，错题会自动进入错题本" />

    <section class="practice-home__shortcuts" aria-label="练习方式">
      <button type="button" class="practice-home__shortcut" @click="router.push('/practice/wrong')">
        <span class="practice-home__shortcut-mark">错</span>
        <span>
          <strong>错题本</strong>
          <small>重做答错的题并标记掌握</small>
        </span>
      </button>
      <button
        v-if="hasPermission(PERMISSIONS.MOCK_VIEW)"
        type="button"
        class="practice-home__shortcut"
        @click="router.push('/practice/mock')"
      >
        <span class="practice-home__shortcut-mark">模</span>
        <span>
          <strong>模拟考试</strong>
          <small>组卷、计时作答与成绩分析</small>
        </span>
      </button>
      <button
        v-if="hasPermission(PERMISSIONS.INTERVIEW_VIEW)"
        type="button"
        class="practice-home__shortcut"
        @click="router.push('/practice/interview')"
      >
        <span class="practice-home__shortcut-mark">面</span>
        <span>
          <strong>复试训练</strong>
          <small>录制作答并获得四维反馈</small>
        </span>
      </button>
    </section>

    <AppSectionCard title="选择练习题">
      <template #actions>
        <el-select
          v-model="selectedSubject"
          class="practice-home__filter"
          placeholder="全部科目"
          clearable
          size="small"
          @change="loadQuestions"
        >
          <el-option v-for="item in subjects" :key="item" :label="item" :value="item" />
        </el-select>
        <el-button size="small" :loading="loading" @click="loadQuestions">刷新</el-button>
      </template>

      <AppAsyncState
        :loading="loading && !items.length"
        :error="errorMessage"
        :empty="!loading && !items.length"
        empty-title="暂无已发布练习题"
        empty-description="当前科目还没有可作答的已发布题目，请切换科目或稍后再试。"
        @retry="loadQuestions"
      >
        <div class="practice-home__grid">
          <article v-for="item in items" :key="item.id" class="practice-home__card">
            <div class="practice-home__card-meta">
              <el-tag size="small" effect="plain">{{ item.subject }}</el-tag>
              <el-tag size="small" type="info" effect="plain">
                {{ difficultyText(item.difficulty) }}
              </el-tag>
            </div>
            <h3 class="practice-home__stem">{{ item.stem }}</h3>
            <div v-if="item.knowledgePoints.length" class="practice-home__points">
              <span v-for="point in item.knowledgePoints" :key="point.id">{{ point.name }}</span>
            </div>
            <el-button type="primary" class="practice-home__start" @click="openQuestion(item.id)">
              开始作答
            </el-button>
          </article>
        </div>
      </AppAsyncState>
    </AppSectionCard>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import { PERMISSIONS } from '../../shared/constants/permissions'
import { usePermission } from '../../shared/utils/permission'
import { fetchPracticeCatalog } from './api/practice.api'
import type { PracticeCatalogItem } from './types'

const router = useRouter()
const { hasPermission } = usePermission()
const selectedSubject = ref('')
const subjects = ref<string[]>([])
const items = ref<PracticeCatalogItem[]>([])
const loading = ref(false)
const errorMessage = ref('')

function difficultyText(value: string): string {
  return ({ EASY: '简单', MEDIUM: '中等', HARD: '困难' } as Record<string, string>)[value] ?? value
}

async function loadQuestions(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchPracticeCatalog(selectedSubject.value)
    items.value = result.items ?? []
    subjects.value = result.subjects ?? []
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '练习题加载失败'
    items.value = []
  } finally {
    loading.value = false
  }
}

function openQuestion(questionId: number): void {
  void router.push(`/practice/question/${questionId}`)
}

onMounted(loadQuestions)
</script>

<style scoped>
.practice-home {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.practice-home__shortcuts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.practice-home__shortcut {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 78px;
  padding: 14px;
  border: 1px solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  color: var(--app-color-text);
  text-align: left;
  background: var(--app-color-surface);
  cursor: pointer;
}

.practice-home__shortcut:hover {
  border-color: var(--app-color-primary);
  background: var(--app-color-surface-soft);
}

.practice-home__shortcut-mark {
  display: grid;
  width: 42px;
  height: 42px;
  flex: none;
  place-items: center;
  border-radius: 13px;
  color: #fff;
  font-weight: 700;
  background: var(--app-gradient-brand);
}

.practice-home__shortcut strong,
.practice-home__shortcut small {
  display: block;
}

.practice-home__shortcut small {
  margin-top: 4px;
  color: var(--app-color-text-muted);
  line-height: 1.45;
}

.practice-home__filter {
  width: 150px;
}

.practice-home__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.practice-home__card {
  display: flex;
  min-width: 0;
  min-height: 190px;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  border: 1px solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: #fff;
}

.practice-home__card-meta,
.practice-home__points {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.practice-home__stem {
  margin: 0;
  flex: 1;
  line-height: 1.65;
  color: var(--app-color-text);
}

.practice-home__points {
  color: var(--app-color-text-muted);
  font-size: 12px;
}

.practice-home__start {
  align-self: flex-start;
}

@media (max-width: 900px) {
  .practice-home__shortcuts,
  .practice-home__grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .practice-home__filter {
    width: 112px;
  }

  .practice-home__shortcut {
    min-height: 70px;
  }
}
</style>
