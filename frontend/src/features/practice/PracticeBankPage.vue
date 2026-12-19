<template>
  <div class="practice-bank" data-persona-avoid>
    <AppPageHeader :title="`${bank?.label ?? '题库'}练习`" description="按顺序完成尚未作答的题目">
      <template #actions>
        <el-button size="small" @click="router.push('/practice')">返回题库</el-button>
      </template>
    </AppPageHeader>

    <AppSectionCard :title="bank?.label ? `${bank.label}进度` : '题库进度'">
      <AppAsyncState
        :loading="loading"
        :error="errorMessage"
        :empty="!loading && !errorMessage && !bank"
        empty-title="题库不存在"
        empty-description="返回刷题首页选择数学一或 408。"
        @retry="loadBank"
      >
        <div v-if="bank" class="practice-bank__summary">
          <div class="practice-bank__count">
            <strong>{{ bank.answered }}</strong>
            <span>/ {{ bank.total }} 题已完成</span>
          </div>
          <el-progress
            :percentage="percent"
            :stroke-width="9"
            :show-text="false"
          />
          <p v-if="bank.completed">
            这个题库已经全部完成。你可以在错题本中继续巩固答错的题目。
          </p>
          <p v-else-if="bank.total">
            下一次会从第一道尚未作答的题目继续。
          </p>
          <p v-else>
            题库当前没有已发布题目，请稍后再试。
          </p>
          <div class="practice-bank__actions">
            <el-button v-if="bank.completed" type="primary" @click="router.push('/practice/wrong')">
              去错题本
            </el-button>
            <el-button v-if="bank.total && !bank.completed" type="primary" @click="startNext">
              继续练习
            </el-button>
          </div>
        </div>
      </AppAsyncState>
    </AppSectionCard>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import { fetchPracticeBank } from './api/practice.api'
import type { PracticeBank } from './types'

const route = useRoute()
const router = useRouter()
const bank = ref<PracticeBank | null>(null)
const loading = ref(false)
const errorMessage = ref('')

const subject = computed(() => String(route.params.subject ?? ''))
const percent = computed(() => {
  if (!bank.value?.total) return 0
  return Math.min(100, Math.round((bank.value.answered / bank.value.total) * 100))
})

async function loadBank(): Promise<void> {
  if (!subject.value) return
  loading.value = true
  errorMessage.value = ''
  try {
    bank.value = await fetchPracticeBank(subject.value)
    if (bank.value.nextQuestionId) startNext()
  } catch (error) {
    bank.value = null
    errorMessage.value = error instanceof Error ? error.message : '题库进度加载失败'
  } finally {
    loading.value = false
  }
}

function startNext(): void {
  if (!bank.value?.nextQuestionId) return
  void router.replace({
    name: 'PracticeQuestion',
    params: { questionId: bank.value.nextQuestionId },
    query: { subject: bank.value.subject },
  })
}

watch(subject, loadBank, { immediate: true })
</script>

<style scoped>
.practice-bank__summary {
  display: flex;
  max-width: 620px;
  flex-direction: column;
  gap: 18px;
}

.practice-bank__count {
  display: flex;
  align-items: baseline;
  gap: 8px;
  color: var(--app-color-text-muted);
}

.practice-bank__count strong {
  color: var(--app-color-text);
  font-size: 36px;
}

.practice-bank__summary p {
  margin: 0;
  color: var(--app-color-text-secondary);
  line-height: 1.7;
}

.practice-bank__actions {
  display: flex;
  gap: 10px;
}
</style>
