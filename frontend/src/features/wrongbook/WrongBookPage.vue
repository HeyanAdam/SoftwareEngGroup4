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
      <section
        v-if="recommendationSource"
        class="wrongbook__recommendation"
        data-test="wrongbook-recommendation"
      >
        <div class="wrongbook__recommendation-head">
          <el-tag type="danger" effect="plain" size="small">错题强化</el-tag>
          <strong>根据最近错题，从题库为你推荐</strong>
        </div>
        <p v-if="recommendationLoading" class="wrongbook__recommendation-note">
          正在从已发布题库筛选同知识点备选题…
        </p>
        <p v-else-if="recommendationError" class="wrongbook__recommendation-note">
          {{ recommendationError }}
        </p>
        <template v-else-if="wrongRecommendations.length">
          <article
            v-for="item in wrongRecommendations"
            :key="item.id"
            class="wrongbook__recommendation-item"
          >
            <div class="wrongbook__recommendation-title">{{ item.title }}</div>
            <p class="wrongbook__recommendation-note">{{ item.reason }}</p>
            <p v-if="item.question?.stemPreview" class="wrongbook__recommendation-stem">
              {{ item.question.stemPreview }}
            </p>
            <div class="wrongbook__recommendation-foot">
              <div class="wrongbook__recommendation-tags">
                <el-tag
                  v-for="tag in item.reasonTags.slice(0, 3)"
                  :key="tag"
                  size="small"
                  effect="plain"
                >
                  {{ tag }}
                </el-tag>
              </div>
              <el-button
                type="primary"
                size="small"
                data-test="wrongbook-recommendation-practice"
                @click="practiceRecommendation(item)"
              >
                做这道推荐题
              </el-button>
            </div>
          </article>
        </template>
        <p v-else class="wrongbook__recommendation-note">
          当前题库暂无该错题知识点的其他已发布备选题。
        </p>
      </section>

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
import type { ChatRecommendation } from '../chat/recommendation.types'
import {
  getWrongQuestionRecommendations,
  getWrongQuestions,
  markQuestionMastered,
} from './api/wrongQuestion.api'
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
const recommendationSource = ref<WrongQuestion | null>(null)
const wrongRecommendations = ref<ChatRecommendation[]>([])
const recommendationLoading = ref(false)
const recommendationError = ref('')
let recommendationRequestSeq = 0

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
    void loadWrongRecommendations(
      rows.value.find((item) => item.knowledgePointId != null),
    )
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : '错题加载失败'
    rows.value = []
    recommendationSource.value = null
    wrongRecommendations.value = []
    loaded.value = true
  } finally {
    loading.value = false
  }
}

async function loadWrongRecommendations(item: WrongQuestion | undefined): Promise<void> {
  const requestSeq = ++recommendationRequestSeq
  if (!item?.knowledgePointId) {
    recommendationSource.value = null
    wrongRecommendations.value = []
    recommendationLoading.value = false
    recommendationError.value = ''
    return
  }
  recommendationSource.value = item
  recommendationLoading.value = true
  recommendationError.value = ''
  try {
    const response = await getWrongQuestionRecommendations(item.questionId)
    if (requestSeq !== recommendationRequestSeq) return
    wrongRecommendations.value = response.items
      .filter((recommendation) =>
        recommendation.status === 'ACTIVE'
        && recommendation.question
        && recommendation.knowledgePoint?.id === item.knowledgePointId,
      )
      .slice(0, 2)
  } catch (error) {
    if (requestSeq !== recommendationRequestSeq) return
    wrongRecommendations.value = []
    recommendationError.value = error instanceof Error
      ? error.message
      : '错题推荐加载失败，请稍后重试'
  } finally {
    if (requestSeq === recommendationRequestSeq) {
      recommendationLoading.value = false
    }
  }
}

function practiceRecommendation(item: ChatRecommendation): void {
  if (!item.question?.id) return
  const query: Record<string, string> = { recommendationId: String(item.id) }
  if (item.subject) query.subject = item.subject
  void router.push({
    name: 'PracticeQuestion',
    params: { questionId: item.question.id },
    query,
  })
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
.wrongbook__recommendation {
  margin-bottom: var(--app-space-4);
  padding: 16px;
  border: 1px solid color-mix(in srgb, var(--el-color-primary) 28%, #fff);
  border-radius: var(--app-radius-lg);
  background: color-mix(in srgb, var(--el-color-primary-light-9) 45%, #fff);
}
.wrongbook__recommendation-head,
.wrongbook__recommendation-foot,
.wrongbook__recommendation-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}
.wrongbook__recommendation-item {
  margin-top: 12px;
  padding: 12px;
  border: 1px solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: #fff;
}
.wrongbook__recommendation-title {
  font-weight: 650;
}
.wrongbook__recommendation-note,
.wrongbook__recommendation-stem {
  margin: 8px 0;
  line-height: 1.65;
}
.wrongbook__recommendation-note {
  color: var(--app-color-text-muted);
  font-size: 13px;
}
.wrongbook__recommendation-stem {
  font-size: 14px;
}
.wrongbook__recommendation-foot {
  justify-content: space-between;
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

  .wrongbook__recommendation-foot {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
