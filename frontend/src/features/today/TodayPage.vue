<template>
  <div class="today-page" data-persona-avoid>
    <AppPageHeader
      title="今日"
      :description="overview ? `已加载 · ${overview.serverTime}` : '你的今日学习主线'"
    >
      <template #actions>
        <el-button size="small" :loading="loading" @click="load">刷新</el-button>
      </template>
    </AppPageHeader>

    <!-- 徽标：全部来自服务端，不在前端计算 -->
    <div v-if="overview" class="today-page__badges">
      <AppStatusTag type="info">今日待办 {{ overview.badges.dueToday }}</AppStatusTag>
      <AppStatusTag type="warning">逾期 {{ overview.badges.overdue }}</AppStatusTag>
      <AppStatusTag type="primary">未读通知 {{ overview.badges.unreadNotifications }}</AppStatusTag>
    </div>

    <AppAsyncState
      :loading="loading && !overview"
      :error="errorMessage"
      :empty="!loading && !errorMessage && !overview"
      empty-title="今日概览暂无数据"
      :empty-description="''"
      :loading-rows="6"
      @retry="load"
    >
      <OverviewSections :overview="overview" @navigate="handleNavigate" />
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError } from '../../shared/api/request'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppStatusTag from '../../shared/components/AppStatusTag.vue'
import { resolveDeepLink } from '../../shared/deeplink'
import { fetchTodayOverview } from './api/today.api'
import OverviewSections from './components/OverviewSections.vue'
import type { DeepLink, TodayOverview } from './types'

const router = useRouter()
const overview = ref<TodayOverview | null>(null)
const loading = ref(false)
const errorMessage = ref('')

/** 跳转唯一出口：deepLink 经共享协议白名单校验，非法路径自动回落今日页 */
function handleNavigate(link: DeepLink): void {
  void router.push(resolveDeepLink(link))
}

/** 缺少接口权限（403）单独提示，其他错误走统一重试卡 */
function messageOf(err: unknown): string {
  if (err instanceof ApiError && err.httpStatus === 403) {
    return '没有查看今日页的权限'
  }
  if (err instanceof Error && err.message) return err.message
  return '今日概览加载失败'
}

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    overview.value = await fetchTodayOverview()
  } catch (err) {
    errorMessage.value = messageOf(err)
    overview.value = null
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.today-page__badges {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: var(--app-space-4);
}
</style>
