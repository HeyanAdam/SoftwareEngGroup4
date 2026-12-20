<template>
  <div
    class="dashboard-page"
    :class="{
      'dashboard-page--screen': screenMode,
      'dashboard-page--expired': staleLevel === 'expired',
    }"
  >
    <header class="dashboard-page__head">
      <div class="dashboard-page__title-wrap">
        <h2 class="dashboard-page__title">{{ screenMode ? '平台数据大屏' : '运营概览' }}</h2>
        <p class="dashboard-page__sub">
          近 {{ days }} 天趋势 · 数据生成于 {{ generatedAtText }}
          <span v-if="dataAgeSeconds !== null" class="dashboard-page__age">
            · 最近一次成功刷新 {{ dataAgeSeconds }} 秒前
          </span>
        </p>
      </div>
      <div class="dashboard-page__actions">
        <el-button size="small" @click="toggleScreenMode">
          {{ screenMode ? '退出大屏（Esc）' : '进入数据大屏' }}
        </el-button>
        <DashboardRefreshBar
          :loading="loading"
          :days="days"
          :last-success-at="lastSuccessAt"
          @refresh="refresh"
          @update:days="handleDaysChange"
        />
      </div>
    </header>

    <!-- 数据陈旧 / 断流显式提示：接口静默不回或长时间失败时，屏上仍是旧数据，
         必须让看屏的人知道这不是实时值，避免"静默定格" -->
    <el-alert
      v-if="staleNotice"
      class="dashboard-page__alert"
      :title="staleNotice"
      :type="staleLevel === 'expired' ? 'error' : 'warning'"
      show-icon
      :closable="false"
    />

    <el-alert
      v-if="errorMessage"
      class="dashboard-page__alert"
      :title="errorMessage"
      type="error"
      show-icon
      :closable="false"
    />

    <section class="dashboard-page__kpis" :class="{ 'is-empty': !kpis.length }">
      <DashboardKpiCard
        v-for="item in kpis"
        :key="item.key"
        :title="item.title"
        :value="item.value"
        :hint="item.hint"
        :tone="item.tone"
      />
    </section>

    <section class="dashboard-page__charts" v-loading="loading && !summary">
      <LazyGate
        :state="trendChart"
        label="登录趋势图表"
        :height="336"
        title="登录趋势"
        :dates="trend.dates"
        :values="trend.logins"
      />
      <LazyGate
        :state="trendChart"
        label="文件上传趋势图表"
        :height="336"
        title="文件上传趋势"
        :dates="trend.dates"
        :values="trend.uploads"
      />
      <LazyGate
        :state="trendChart"
        label="聊天消息趋势图表"
        :height="336"
        title="聊天消息趋势"
        :dates="trend.dates"
        :values="trend.chatMessages"
      />
      <DashboardTrendChart
        title="刷题与模考提交趋势"
        :dates="trend.dates"
        :values="trend.practiceAttempts ?? []"
      />
    </section>

    <section class="dashboard-page__panels" v-loading="loading && !summary">
      <DashboardSystemPanel v-if="summary" :system="summary.system" />
      <DashboardQueuePanel
        v-if="summary"
        :system="summary.system"
        :replaying-key="replayingQueueKey"
        :can-replay="canReplayMq"
        @replay="handleReplay"
      />
    </section>

    <p v-if="!summary && !loading && !errorMessage" class="dashboard-page__placeholder">
      暂无数据
    </p>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import DashboardKpiCard from './components/DashboardKpiCard.vue'
import LazyGate from '../perf/LazyGate.vue'
import { createLazyComponent } from '../perf/lazyComponent'
import DashboardSystemPanel from './components/DashboardSystemPanel.vue'
import DashboardQueuePanel from './components/DashboardQueuePanel.vue'
import DashboardRefreshBar from './components/DashboardRefreshBar.vue'
import { getDashboardSummary, replayDeadLetter } from './api/dashboard.api'
import { useAdminAuthStore } from '../../../app/stores/adminAuth'
import { PERMISSIONS } from '../../../shared/constants/permissions'
import { formatBytes, formatClock, formatDateTime } from './utils/format'
import type { AdminDashboardSummary, DashboardDays, KpiItem } from './types'

/* ==========================================================================
   【本地调试区｜提交前必须保持为注释状态，不要取消注释后 commit】
   本页面默认只调用真实接口。想在没有后端的情况下看样式时，
   在你本机临时改两处即可（改完调试完请恢复原样）：
     1) 取消下一行注释：
        // import { mockDashboardNormal } from './mock/dashboard.mock'
     2) 在 refresh() 成功分支前临时插入一行：
        // summary.value = mockDashboardNormal; lastSuccessAt.value = new Date(); return
   ========================================================================== */

/** 轮询间隔：15 秒（与后端缓存 TTL 一致） */
const REFRESH_MS = 15_000

/**
 * 陈旧判定阈值：两倍轮询周期仍未拿到成功数据即视为滞后，
 * 四倍周期（60 秒）视为疑似断流。与 REFRESH_MS 绑定，改轮询间隔时自动跟着变。
 */
const STALE_WARN_MS = REFRESH_MS * 2
const STALE_EXPIRED_MS = REFRESH_MS * 4

/**
 * 图表组件含 ECharts，单独拆 chunk。
 * 图表属于首屏内容，所以挂载后立即加载，不延迟到用户交互。
 */
const trendChart = createLazyComponent(() => import('./components/DashboardTrendChart.vue'))

const days = ref<DashboardDays>(7)
const summary = ref<AdminDashboardSummary | null>(null)
const loading = ref(false)
const lastSuccessAt = ref<Date | null>(null)
const errorMessage = ref('')
const screenMode = ref(false)
const replayingQueueKey = ref('')
const adminAuthStore = useAdminAuthStore()
const canReplayMq = computed(() => adminAuthStore.hasPermission(PERMISSIONS.MQ_MANAGE))

let refreshTimer: ReturnType<typeof setInterval> | undefined
/** 单飞标记：上一次请求未结束时不重复发起，避免并发打爆接口 */
let inFlight = false

/** 秒级时钟：只用于计算"数据已 N 秒未更新"，不参与请求 */
const nowMs = ref(Date.now())
let clockTimer: ReturnType<typeof setInterval> | undefined

/** 距上次成功刷新的秒数；从未成功过则为 null（此时不报陈旧，避免首屏就告警） */
const dataAgeSeconds = computed<number | null>(() => {
  if (!lastSuccessAt.value) return null
  const elapsed = nowMs.value - lastSuccessAt.value.getTime()
  return elapsed < 0 ? 0 : Math.floor(elapsed / 1000)
})

const staleLevel = computed<'fresh' | 'stale' | 'expired'>(() => {
  if (!lastSuccessAt.value || dataAgeSeconds.value === null) return 'fresh'
  const elapsed = dataAgeSeconds.value * 1000
  if (elapsed >= STALE_EXPIRED_MS) return 'expired'
  if (elapsed >= STALE_WARN_MS) return 'stale'
  return 'fresh'
})

/** 陈旧/断流提示文案：说明"是什么时候的数据"，而不是只说失败 */
const staleNotice = computed<string>(() => {
  if (!lastSuccessAt.value || dataAgeSeconds.value === null) return ''
  if (staleLevel.value === 'fresh') return ''
  const at = formatClock(lastSuccessAt.value)
  if (staleLevel.value === 'expired') {
    return `数据已 ${dataAgeSeconds.value} 秒未更新（最后成功 ${at}），疑似断流，屏上为历史数据，请检查后端与大屏所在网络`
  }
  return `数据已 ${dataAgeSeconds.value} 秒未更新（最后成功 ${at}），正在等待下一次刷新`
})

const trend = computed(() => summary.value?.trend ?? { dates: [], logins: [], uploads: [], chatMessages: [], practiceAttempts: [] })

const generatedAtText = computed(() =>
  summary.value ? formatDateTime(summary.value.generatedAt) : '—',
)

/**
 * 拉取大屏数据。
 * 失败时保留旧数据，仅在顶部提示，不让页面变成空白。
 */
async function refresh(): Promise<void> {
  if (inFlight) return
  inFlight = true
  loading.value = true
  try {
    const data = await getDashboardSummary(days.value)
    summary.value = data
    lastSuccessAt.value = new Date()
    errorMessage.value = ''
  } catch (error) {
    const message = error instanceof Error ? error.message : '未知错误'
    errorMessage.value = `数据刷新失败：${message}（当前展示的是上次成功数据）`
  } finally {
    loading.value = false
    inFlight = false
  }
}

function startTimer(): void {
  stopTimer()
  refreshTimer = setInterval(() => {
    // 页面被切到后台时不发请求，节省资源也避免无意义报错
    if (document.visibilityState === 'visible') {
      void refresh()
    }
  }, REFRESH_MS)
}

function stopTimer(): void {
  if (refreshTimer !== undefined) {
    clearInterval(refreshTimer)
    refreshTimer = undefined
  }
}

/** 页面隐藏则暂停轮询；重新可见立刻补一次刷新并恢复轮询 */
function handleVisibilityChange(): void {
  if (document.visibilityState === 'visible') {
    void refresh()
    startTimer()
  } else {
    stopTimer()
  }
}

function handleDaysChange(next: DashboardDays): void {
  if (days.value === next) return
  days.value = next
}

async function handleReplay(queueKey: string): Promise<void> {
  if (replayingQueueKey.value) return
  try {
    await ElMessageBox.confirm(
      '将死信队列队首最多 100 条消息重新投递到对应主队列，确定继续？',
      '重放死信消息',
      {
        type: 'warning',
        confirmButtonText: '开始重放',
        cancelButtonText: '取消',
      },
    )
  } catch {
    return
  }
  replayingQueueKey.value = queueKey
  try {
    const result = await replayDeadLetter(queueKey, 100)
    ElMessage.success(`重放完成：成功 ${result.replayed} 条，失败 ${result.failed} 条`)
    await refresh()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '死信重放失败')
  } finally {
    replayingQueueKey.value = ''
  }
}

function toggleScreenMode(): void {
  screenMode.value = !screenMode.value
  document.body.style.overflow = screenMode.value ? 'hidden' : ''
}

function handleScreenKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && screenMode.value) toggleScreenMode()
}

/** KPI 卡片：主指标放大，其余指标收进 hint，保持首排 4 张卡的版式 */
const kpis = computed<KpiItem[]>(() => {
  const cards = summary.value?.cards
  if (!cards) return []
  return [
    {
      key: 'users',
      title: '注册用户',
      value: cards.totalUsers,
      hint: `启用 ${cards.enabledUsers}｜今日登录 ${cards.todayLogins}｜失败 ${cards.todayLoginFailures}`,
      tone: cards.todayLoginFailures > 0 ? 'warning' : 'primary',
    },
    {
      key: 'practice',
      title: '刷题与模考提交',
      value: cards.practiceAttempts ?? 0,
      hint: `正确 ${cards.correctAttempts ?? 0}｜活跃学生 ${cards.activePracticeUsers ?? 0}`,
      tone: 'success',
    },
    {
      key: 'documents',
      title: '知识库文档',
      value: cards.documents,
      hint: `文件 ${cards.files}｜占用 ${formatBytes(cards.storageBytes)}｜解析失败 ${cards.failedDocuments}`,
      tone: cards.failedDocuments > 0 ? 'warning' : 'success',
    },
    {
      key: 'chat',
      title: '聊天消息',
      value: cards.chatMessages,
      hint: `今日 ${cards.todayChatMessages}｜会话 ${cards.conversations}`,
      tone: 'primary',
    },
  ]
})

watch(days, () => {
  void refresh()
})

onMounted(() => {
  void trendChart.load()
  void refresh()
  startTimer()
  clockTimer = setInterval(() => {
    nowMs.value = Date.now()
  }, 1000)
  document.addEventListener('visibilitychange', handleVisibilityChange)
  window.addEventListener('keydown', handleScreenKeydown)
})

onUnmounted(() => {
  stopTimer()
  if (clockTimer !== undefined) {
    clearInterval(clockTimer)
    clockTimer = undefined
  }
  document.removeEventListener('visibilitychange', handleVisibilityChange)
  window.removeEventListener('keydown', handleScreenKeydown)
  document.body.style.overflow = ''
})
</script>

<style scoped>
.dashboard-page {
  padding: 16px 20px 24px;
  box-sizing: border-box;
}

.dashboard-page__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.dashboard-page__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.dashboard-page--screen {
  position: fixed;
  z-index: 3000;
  inset: 0;
  overflow: auto;
  padding: clamp(18px, 3vw, 36px);
  background:
    radial-gradient(circle at 10% 10%, #e8f4e3 0, transparent 35%),
    #f7faf8;
}

.dashboard-page__age {
  margin-left: 2px;
}

/* 确认断流时把数字区降饱和：一眼能看出"这不是实时值"，但不遮住具体内容 */
.dashboard-page--expired .dashboard-page__kpis {
  filter: grayscale(0.55);
  opacity: 0.85;
  transition: opacity 0.3s ease;
}

/* 投屏窄屏兜底：1366×768 及更小的投影仪上，双列会挤压折线图，
   这里改成按可用宽度自动折叠，避免图表被压成一条线 */
.dashboard-page--screen .dashboard-page__charts,
.dashboard-page--screen .dashboard-page__panels {
  grid-template-columns: repeat(auto-fit, minmax(360px, 1fr));
}

.dashboard-page--screen .dashboard-page__kpis {
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
}

.dashboard-page--screen .dashboard-page__title {
  font-size: clamp(22px, 2.2vw, 34px);
}

.dashboard-page--screen :deep(.dashboard-trend-chart) {
  min-height: 320px;
}

.dashboard-page__title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
}

.dashboard-page__sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.dashboard-page__alert {
  margin-bottom: 12px;
}

.dashboard-page__kpis {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.dashboard-page__charts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.dashboard-page__panels {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.dashboard-page__placeholder {
  margin-top: 24px;
  text-align: center;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

/* 1024 宽度：KPI 两列，图表仍两列 */
@media (max-width: 1200px) {
  .dashboard-page__kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

/* 768 宽度：全部单列，便于手机查看 */
@media (max-width: 900px) {
  .dashboard-page {
    padding: 12px;
  }

  .dashboard-page__charts,
  .dashboard-page__panels {
    grid-template-columns: minmax(0, 1fr);
  }

}
</style>
