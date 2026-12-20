<template>
  <div class="practice-home" data-persona-avoid>
    <AppPageHeader title="刷题练习" description="选择一个题库，系统会从你尚未完成的题目继续">
      <template #actions>
        <el-button size="small" :loading="loading" @click="loadBanks">刷新进度</el-button>
      </template>
    </AppPageHeader>

    <AppSectionCard title="我的题库">
      <AppAsyncState
        :loading="loading && !banks.length"
        :error="errorMessage"
        :empty="!loading && !banks.length"
        empty-title="暂无可用题库"
        empty-description="数学一和 408 题库尚未开放，请稍后再试。"
        @retry="loadBanks"
      >
        <div class="practice-home__banks">
          <article v-for="bank in banks" :key="bank.subject" class="practice-bank-card">
            <div class="practice-bank-card__head">
              <div>
                <span class="practice-bank-card__eyebrow">题库</span>
                <h3>{{ bank.label }}</h3>
              </div>
              <el-tag v-if="bank.completed" type="success" effect="plain">已完成</el-tag>
              <el-tag v-else-if="bank.total" type="info" effect="plain">
                {{ bank.answered }} / {{ bank.total }}
              </el-tag>
            </div>

            <div class="practice-bank-card__summary">
              <span>共 {{ bank.total }} 题</span>
              <span v-if="bank.answered">已完成 {{ bank.answered }} 题</span>
              <span v-if="!bank.total">题库暂未发布</span>
            </div>

            <el-progress
              v-if="bank.total"
              :percentage="progressPercent(bank)"
              :stroke-width="7"
              :show-text="false"
            />

            <el-button
              type="primary"
              class="practice-bank-card__action"
              :disabled="!bank.total"
              @click="openBank(bank)"
            >
              {{ actionText(bank) }}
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
import { fetchPracticeBanks } from './api/practice.api'
import type { PracticeBank } from './types'

const router = useRouter()
const banks = ref<PracticeBank[]>([])
const loading = ref(false)
const errorMessage = ref('')

function progressPercent(bank: PracticeBank): number {
  if (!bank.total) return 0
  return Math.min(100, Math.round((bank.answered / bank.total) * 100))
}

function actionText(bank: PracticeBank): string {
  if (!bank.total) return '暂不可用'
  if (bank.completed) return '查看完成情况'
  return bank.answered ? '继续练习' : '开始练习'
}

async function loadBanks(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    banks.value = (await fetchPracticeBanks()) ?? []
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '题库进度加载失败'
    banks.value = []
  } finally {
    loading.value = false
  }
}

function openBank(bank: PracticeBank): void {
  if (bank.nextQuestionId) {
    void router.push({
      name: 'PracticeQuestion',
      params: { questionId: bank.nextQuestionId },
      query: { subject: bank.subject },
    })
    return
  }
  void router.push({ name: 'PracticeBank', params: { subject: bank.subject } })
}

onMounted(loadBanks)
</script>

<style scoped>
.practice-home {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.practice-home__banks {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.practice-bank-card {
  display: flex;
  min-width: 0;
  min-height: 230px;
  flex-direction: column;
  gap: 18px;
  padding: 22px;
  border: 1px solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: linear-gradient(145deg, #fff 0%, #f7fbf5 100%);
}

.practice-bank-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.practice-bank-card__eyebrow {
  color: var(--app-color-text-muted);
  font-size: 12px;
  letter-spacing: 0.12em;
}

.practice-bank-card h3 {
  margin: 4px 0 0;
  font-size: 24px;
  color: var(--app-color-text);
}

.practice-bank-card__summary {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  color: var(--app-color-text-muted);
  font-size: 13px;
}

.practice-bank-card__action {
  align-self: flex-start;
  min-width: 112px;
  margin-top: auto;
}

@media (max-width: 900px) {
  .practice-home__banks {
    grid-template-columns: 1fr;
  }
}
</style>
