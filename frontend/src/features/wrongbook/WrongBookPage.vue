<template>
  <div class="wrongbook">
    <AppPageHeader title="错题本" :description="`共 ${total} 道待复习错题`">
      <template #actions>
        <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
      </template>
    </AppPageHeader>

    <div class="wrongbook__filters">
      <el-input
        v-model="subjectInput"
        placeholder="学科筛选"
        size="small"
        clearable
        style="width: 160px"
        @keyup.enter="applyFilter"
        @clear="applyFilter"
      />
      <el-button size="small" @click="applyFilter">筛选</el-button>
    </div>

    <AppAsyncState
      :loading="loading && !loaded"
      :error="errorMessage"
      :empty="loaded && rows.length === 0"
      empty-title="暂无错题"
      empty-description="做错的题目会汇总到这里"
      @retry="reload"
    >
      <ul class="wrongbook__list">
        <li v-for="item in rows" :key="item.questionId" class="wrongbook__row">
          <div class="wrongbook__row-main">
            <AppMathText class="wrongbook__stem" :source="item.stemPreview" />
            <span class="wrongbook__muted">
              <span>{{ difficultyLabel(item.difficulty) }}</span>
              <span aria-hidden="true">·</span>
              <span>错 {{ item.wrongCount }} 次</span>
              <span aria-hidden="true">·</span>
              <time :datetime="item.lastWrongAt">{{ formatWrongAt(item.lastWrongAt) }}</time>
            </span>
          </div>
          <div class="wrongbook__actions">
            <el-button size="small" :disabled="!item.deepLink" @click="redo(item)">重做</el-button>
            <el-button
              size="small"
              :loading="masteringId === item.questionId"
              @click="markMastered(item.questionId)"
            >
              已掌握
            </el-button>
          </div>
        </li>
      </ul>

      <el-pagination
        v-if="total > 0"
        class="wrongbook__pager"
        layout="prev, pager, next"
        :current-page="page"
        :page-size="size"
        :total="total"
        @current-change="handlePageChange"
      />
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppMathText from '../../shared/components/AppMathText.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import { resolveDeepLink } from '../../shared/deeplink'
import { getWrongQuestions, markQuestionMastered } from './api/wrongQuestion.api'
import { difficultyLabel } from '../today/utils'
import type { WrongQuestion } from './types'
import { formatWrongAt } from './utils'

const router = useRouter()
const rows = ref<WrongQuestion[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const subject = ref('')
const subjectInput = ref('')
const loading = ref(false)
const loaded = ref(false)
const errorMessage = ref('')
const masteringId = ref<number | null>(null)

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    const res = await getWrongQuestions({
      page: page.value,
      size,
      ...(subject.value ? { subject: subject.value } : {}),
    })
    rows.value = res.items
    total.value = res.total
    // 删除/筛选后当前页可能为空：回退到上一页并重新拉取（手册 §7.3）
    if (rows.value.length === 0 && page.value > 1) {
      page.value -= 1
      await load()
      return
    }
    loaded.value = true
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : '错题加载失败'
    rows.value = []
    loaded.value = true
  } finally {
    loading.value = false
  }
}

function reload(): void {
  page.value = 1
  void load()
}

function applyFilter(): void {
  subject.value = subjectInput.value.trim()
  page.value = 1 // 筛选条件变化回第 1 页
  void load()
}

function handlePageChange(next: number): void {
  page.value = next
  void load()
}

/** 重做走 deepLink 唯一出口：白名单校验由 resolveDeepLink 负责，不自行拼题干路径 */
function redo(item: WrongQuestion): void {
  if (!item.deepLink) return
  void router.push(resolveDeepLink(item.deepLink))
}

async function markMastered(questionId: number): Promise<void> {
  if (masteringId.value !== null) return
  masteringId.value = questionId
  try {
    await markQuestionMastered(questionId)
    ElMessage.success('已标记为掌握，并移出待复习错题')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败，请重试')
  } finally {
    masteringId.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.wrongbook__filters {
  display: flex;
  gap: 8px;
  margin-bottom: var(--app-space-4);
}
.wrongbook__list {
  margin: 0;
  padding: 0;
  list-style: none;
}
.wrongbook__row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  padding: 16px 0;
  border-bottom: 1px solid var(--app-color-border);
}
.wrongbook__row-main {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 5px;
}
.wrongbook__stem {
  width: 100%;
  color: var(--app-color-text);
  font-size: 15px;
  line-height: 1.75;
}
.wrongbook__muted {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  color: var(--app-color-text-muted);
  font-size: 12px;
  line-height: 1.5;
}
.wrongbook__actions {
  display: flex;
  gap: 6px;
  flex: none;
  padding-top: 1px;
}
.wrongbook__pager {
  margin-top: var(--app-space-4);
  justify-content: flex-end;
}

@media (max-width: 600px) {
  .wrongbook__filters {
    align-items: stretch;
  }

  .wrongbook__filters :deep(.el-input) {
    min-width: 0;
    flex: 1;
  }

  .wrongbook__row {
    align-items: stretch;
    flex-direction: column;
  }

  .wrongbook__actions :deep(.el-button) {
    min-height: 44px;
  }
}
</style>
