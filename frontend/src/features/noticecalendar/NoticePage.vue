<template>
  <div class="notice-page">
    <AppPageHeader
      title="资讯与提醒"
      description="考研日历节点与政策、院校通知；日历节点按往年节奏给出，具体以官方公告为准。"
    />

    <el-tabs v-model="activeTab" class="notice-page__tabs" @tab-change="handleTabChange">
      <el-tab-pane label="考试日历" name="calendar" />
      <el-tab-pane label="政策与通知" name="notice" />
    </el-tabs>

    <AppSectionCard v-if="activeTab === 'calendar'" title="2027 考研日历（参考节点）">
      <AppAsyncState
        :loading="calendarLoading"
        :loading-rows="5"
        :error="calendarError"
        :empty="!calendarLoading && !calendarError && calendar.length === 0"
        empty-title="暂无已发布节点"
        empty-description="管理员发布考试节点后会出现在这里；草稿节点不会展示。"
        @retry="loadCalendar"
      >
        <div class="calendar-overview">
          <div class="calendar-overview__copy">
            <span>备考进度</span>
            <strong>{{ completedCalendarCount }} / {{ calendar.length }} 个节点已完成</strong>
          </div>
          <div class="calendar-overview__progress">
            <el-progress
              :percentage="calendarProgress"
              :stroke-width="8"
              :show-text="false"
            />
          </div>
        </div>

        <ol class="calendar-timeline">
          <li
            v-for="row in calendarRows"
            :key="row.node.id"
            class="calendar-timeline__item"
            :class="`calendar-timeline__item--${row.status}`"
          >
            <span class="calendar-timeline__marker" aria-hidden="true">
              <span class="calendar-timeline__dot"></span>
            </span>

            <article class="calendar-timeline__card">
              <div class="calendar-timeline__top">
                <div class="calendar-timeline__date">
                  <time>{{ formatDate(row.node.startDate) }}</time>
                  <span v-if="row.node.endDate && row.node.endDate !== row.node.startDate">
                    至 {{ formatDate(row.node.endDate) }}
                  </span>
                </div>
                <span class="calendar-timeline__status">
                  {{ statusText(row.node, row.status) }}
                </span>
              </div>

              <div class="calendar-timeline__head">
                <span class="calendar-timeline__stage">{{ row.node.stage }}</span>
                <h3>{{ row.node.title }}</h3>
              </div>
              <p v-if="row.node.content" class="calendar-timeline__content">
                {{ row.node.content }}
              </p>
            </article>
          </li>
        </ol>
      </AppAsyncState>
    </AppSectionCard>

    <AppSectionCard v-else title="政策与院校通知">
      <template #actions>
        <div class="notice-page__actions">
          <span v-if="unreadCount > 0" class="notice-page__unread">未读 {{ unreadCount }} 条</span>
          <el-button v-if="unreadCount > 0" link type="primary" size="small" @click="markAllRead">
            全部已读
          </el-button>
          <el-select
            v-model="category"
            size="small"
            class="notice-page__filter"
            placeholder="全部"
            @change="loadNotices(1)"
          >
            <el-option label="全部" value="" />
            <el-option label="政策" value="POLICY" />
            <el-option label="院校" value="SCHOOL" />
            <el-option label="考试" value="EXAM" />
          </el-select>
        </div>
      </template>

      <AppAsyncState
        :loading="noticeLoading"
        :loading-rows="5"
        :error="noticeError"
        :empty="!noticeLoading && !noticeError && notices.length === 0"
        empty-title="暂无通知"
        empty-description="只展示已发布的通知，草稿不会出现在这里。"
        @retry="loadNotices(noticePage)"
      >
        <ul class="notice-list">
          <li
            v-for="item in notices"
            :key="item.id"
            class="notice-list__item"
            :class="{ 'notice-list__item--unread': !readIds.has(item.id) }"
            @click="openNotice(item.id)"
          >
            <div class="notice-list__head">
              <span
                class="notice-list__dot"
                :class="{ 'notice-list__dot--read': readIds.has(item.id) }"
                :aria-label="readIds.has(item.id) ? '已读' : '未读'"
              />
              <span class="notice-list__tag" :class="`notice-list__tag--${CATEGORY_META[item.category]?.tone ?? 'policy'}`">
                {{ CATEGORY_META[item.category]?.label ?? item.category }}
              </span>
              <h3 class="notice-list__title">{{ item.title }}</h3>
              <time class="notice-list__time">{{ formatDateTime(item.publishAt) }}</time>
            </div>
            <p v-if="item.summary" class="notice-list__summary">{{ item.summary }}</p>
            <p v-if="item.schoolName" class="notice-list__school">关联院校：{{ item.schoolName }}</p>
          </li>
        </ul>

        <div v-if="noticeTotal > noticeSize" class="notice-page__pager">
          <el-pagination
            layout="prev, pager, next"
            :current-page="noticePage"
            :page-size="noticeSize"
            :total="noticeTotal"
            background
            @current-change="loadNotices"
          />
        </div>
      </AppAsyncState>
    </AppSectionCard>

    <el-drawer v-model="drawerOpen" :title="detail?.title ?? '通知详情'" size="46%">
      <div v-if="detailLoading" class="notice-page__detail-loading">加载中…</div>
      <article v-else-if="detail" class="notice-detail">
        <p class="notice-detail__meta">
          <span>{{ CATEGORY_META[detail.category]?.label ?? detail.category }}</span>
          <span>{{ formatDateTime(detail.publishAt) }}</span>
          <a v-if="schoolLink" href="#" @click.prevent="goDeepLink">
            {{ detail.deepLink?.label ?? '查看关联院校' }} →
          </a>
        </p>
        <p v-if="detail.summary" class="notice-detail__summary">{{ detail.summary }}</p>
        <div class="notice-detail__content">{{ detail.content }}</div>
        <p v-if="detail.sourceUrl" class="notice-detail__source">
          <a :href="detail.sourceUrl" target="_blank" rel="noreferrer">查看官方原文 →</a>
        </p>
      </article>
      <p v-else class="notice-page__detail-loading">通知不存在或未发布</p>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
/**
 * 资讯与提醒页（/notices）。同时承接通知 actionPath（/notices?notice=12、?tab=calendar）。
 *
 * 只调学生端接口：草稿态通知后端直接 404，这里也只展示「加载失败」而不是兜底内容。
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import { ApiError } from '../../shared/api/request'
import { resolveDeepLink } from '../../shared/deeplink'
import { getNotice, listCalendar, listNotices } from './api/notice.api'
import {
  loadReadIds,
  markAllReadIds,
  markReadId,
  saveReadIds,
} from './readState'
import {
  CATEGORY_META,
  calendarNodeStatus,
  daysUntil,
  formatDate,
  formatDateTime,
  type CalendarNodeStatus,
  type CalendarItem,
  type NoticeCategory,
  type NoticeDetail,
  type NoticeSummary,
} from './types'

const route = useRoute()
const router = useRouter()

const activeTab = ref<'calendar' | 'notice'>('calendar')
const calendar = ref<CalendarItem[]>([])
const calendarLoading = ref(false)
const calendarError = ref('')
const calendarRows = computed(() =>
  calendar.value.map((node) => ({ node, status: calendarNodeStatus(node) })),
)
const completedCalendarCount = computed(
  () => calendarRows.value.filter((row) => row.status === 'completed').length,
)
const calendarProgress = computed(() =>
  calendar.value.length
    ? Math.round((completedCalendarCount.value / calendar.value.length) * 100)
    : 0,
)

const notices = ref<NoticeSummary[]>([])
const noticeLoading = ref(false)
const noticeError = ref('')
const noticePage = ref(1)
const noticeSize = 10
const noticeTotal = ref(0)
const category = ref<NoticeCategory | ''>('')

const drawerOpen = ref(false)
const detail = ref<NoticeDetail | null>(null)
const detailLoading = ref(false)

/** 已读标记只存本地：通知是全站广播，学生侧没有「已读回执」接口，本地记录足够支撑未读角标 */
const readIds = ref<Set<number>>(loadReadIds())

const unreadCount = computed(() => notices.value.filter((item) => !readIds.value.has(item.id)).length)

function markRead(id: number): void {
  const next = markReadId(readIds.value, id)
  if (next === readIds.value) return
  readIds.value = next
  saveReadIds(next)
}

function markAllRead(): void {
  if (notices.value.length === 0) return
  const next = markAllReadIds(readIds.value, notices.value.map((item) => item.id))
  if (next === readIds.value) return
  readIds.value = next
  saveReadIds(next)
}

/** 详情里的站内跳转：一律过 resolveDeepLink，非法路径返回空串就不渲染入口 */
const schoolLink = computed(() =>
  detail.value?.deepLink ? resolveDeepLink(detail.value.deepLink, '') : '',
)

function goDeepLink(): void {
  if (!schoolLink.value) {
    ElMessage.warning('该跳转暂不可用')
    return
  }
  router.push(schoolLink.value)
}

const pendingNoticeId = computed(() => {
  const raw = Number(route.query.notice)
  return Number.isFinite(raw) && raw > 0 ? raw : null
})

async function loadCalendar(): Promise<void> {
  calendarLoading.value = true
  calendarError.value = ''
  try {
    calendar.value = await listCalendar()
  } catch (error) {
    calendarError.value = error instanceof ApiError ? error.message : '日历加载失败'
  } finally {
    calendarLoading.value = false
  }
}

async function loadNotices(page = 1): Promise<void> {
  noticePage.value = page
  noticeLoading.value = true
  noticeError.value = ''
  try {
    const result = await listNotices(category.value, page, noticeSize)
    notices.value = result.items
    noticeTotal.value = result.total
  } catch (error) {
    noticeError.value = error instanceof ApiError ? error.message : '通知加载失败'
  } finally {
    noticeLoading.value = false
  }
}

async function openNotice(id: number): Promise<void> {
  drawerOpen.value = true
  detailLoading.value = true
  detail.value = null
  markRead(id)
  try {
    detail.value = await getNotice(id)
  } catch (error) {
    detail.value = null
    ElMessage.warning(error instanceof ApiError ? error.message : '通知加载失败')
  } finally {
    detailLoading.value = false
  }
}

function statusText(node: CalendarItem, status: CalendarNodeStatus): string {
  if (status === 'completed') return '已完成'
  if (status === 'current') return '进行中'
  const days = daysUntil(node.startDate)
  if (days === null) return '时间待公布'
  return days === 0 ? '就是今天' : `还有 ${days} 天`
}

function handleTabChange(name: string | number): void {
  if (name === 'notice' && notices.value.length === 0) {
    loadNotices(1)
  }
}

onMounted(async () => {
  await Promise.all([loadCalendar(), loadNotices(1)])
  if (route.query.tab === 'notice') {
    activeTab.value = 'notice'
  }
  if (route.query.tab === 'calendar') {
    activeTab.value = 'calendar'
  }
  if (pendingNoticeId.value) {
    activeTab.value = 'notice'
    await openNotice(pendingNoticeId.value)
  }
})
</script>

<style scoped>
.notice-page {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.notice-page__tabs {
  --el-color-primary: var(--app-color-primary);
}

.notice-page__actions {
  display: flex;
  align-items: center;
  gap: var(--app-space-3);
}

.notice-page__unread {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-primary-strong);
}

.notice-page__filter {
  width: 110px;
}

.calendar-overview {
  display: flex;
  align-items: center;
  gap: 24px;
  margin-bottom: 24px;
  padding: 16px 18px;
  border: 1px solid color-mix(in srgb, var(--app-color-primary) 16%, var(--app-color-border));
  border-radius: var(--app-radius-lg);
  background: linear-gradient(135deg, #f5faf2 0%, #ffffff 70%);
}

.calendar-overview__copy {
  display: flex;
  flex: none;
  min-width: 190px;
  flex-direction: column;
  gap: 4px;
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-xs);
}

.calendar-overview__copy strong {
  color: var(--app-color-text);
  font-size: var(--app-font-size-sm);
}

.calendar-overview__progress {
  flex: 1;
  min-width: 160px;
}

.calendar-timeline {
  margin: 0;
  padding: 4px 0 0;
  list-style: none;
}

.calendar-timeline__item {
  position: relative;
  padding: 0 0 18px 46px;
}

.calendar-timeline__item:not(:last-child)::before {
  position: absolute;
  top: 30px;
  bottom: -12px;
  left: 16px;
  width: 2px;
  border-radius: 2px;
  background: #dce7de;
  content: '';
}

.calendar-timeline__item--completed:not(:last-child)::before {
  background: color-mix(in srgb, var(--app-color-primary) 58%, #fff);
}

.calendar-timeline__marker {
  position: absolute;
  z-index: 1;
  top: 20px;
  left: 6px;
  display: grid;
  width: 22px;
  height: 22px;
  place-items: center;
  border-radius: 50%;
  background: #ffffff;
}

.calendar-timeline__dot {
  width: 13px;
  height: 13px;
  border: 2px solid #b9c8bd;
  border-radius: 50%;
  background: #ffffff;
  transition:
    transform var(--app-motion-fast) var(--app-ease-standard),
    background-color var(--app-motion-fast) var(--app-ease-standard);
}

.calendar-timeline__item--completed .calendar-timeline__dot {
  border-color: var(--app-color-primary);
  background: var(--app-color-primary);
  box-shadow: 0 0 0 4px color-mix(in srgb, var(--app-color-primary) 13%, transparent);
}

.calendar-timeline__item--current .calendar-timeline__marker {
  border: 2px solid color-mix(in srgb, var(--app-color-primary) 46%, #fff);
  background: #ffffff;
}

.calendar-timeline__item--current .calendar-timeline__dot {
  width: 9px;
  height: 9px;
  border: 0;
  background: var(--app-color-primary);
}

.calendar-timeline__card {
  padding: 14px 16px;
  border: 1px solid var(--app-color-border);
  border-radius: 16px;
  background: #ffffff;
  transition:
    border-color var(--app-motion-fast) var(--app-ease-standard),
    box-shadow var(--app-motion-fast) var(--app-ease-standard),
    transform var(--app-motion-fast) var(--app-ease-standard);
}

.calendar-timeline__item:hover .calendar-timeline__card {
  border-color: color-mix(in srgb, var(--app-color-primary) 28%, var(--app-color-border));
  box-shadow: 0 8px 24px rgb(50 83 57 / 7%);
  transform: translateY(-1px);
}

.calendar-timeline__item--completed .calendar-timeline__card {
  background: #fbfdfb;
}

.calendar-timeline__item--current .calendar-timeline__card {
  border-color: color-mix(in srgb, var(--app-color-primary) 42%, #fff);
  background: #f7fbf4;
  box-shadow: 0 8px 24px rgb(65 112 72 / 9%);
}

.calendar-timeline__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.calendar-timeline__date {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-xs);
}

.calendar-timeline__date time {
  color: var(--app-color-text-secondary);
  font-weight: 650;
}

.calendar-timeline__status {
  flex: none;
  padding: 2px 9px;
  border-radius: var(--app-radius-pill);
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-xs);
  background: #f0f3f1;
}

.calendar-timeline__item--completed .calendar-timeline__status {
  color: var(--app-color-primary-strong);
  background: #e7f2e3;
}

.calendar-timeline__item--current .calendar-timeline__status {
  color: #ffffff;
  background: var(--app-color-primary);
}

.calendar-timeline__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}

.calendar-timeline__stage {
  padding: 1px 8px;
  border-radius: var(--app-radius-pill);
  color: var(--app-color-primary-strong);
  font-size: var(--app-font-size-xs);
  background: #eef6ea;
}

.calendar-timeline__head h3 {
  margin: 0;
  font-size: var(--app-font-size-sm);
  font-weight: 600;
  color: var(--app-color-text);
}

.calendar-timeline__content {
  margin: 9px 0 0;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-secondary);
  line-height: 1.75;
}

@media (max-width: 640px) {
  .calendar-overview {
    align-items: stretch;
    flex-direction: column;
    gap: 12px;
  }

  .calendar-timeline__item {
    padding-left: 38px;
  }

  .calendar-timeline__item:not(:last-child)::before {
    left: 14px;
  }

  .calendar-timeline__marker {
    left: 4px;
  }

  .calendar-timeline__top {
    align-items: flex-start;
    flex-direction: column;
    gap: 8px;
  }
}

.notice-list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
  margin: 0;
  padding: 0;
  list-style: none;
}

.notice-list__item {
  padding: var(--app-space-3) var(--app-space-4);
  border: var(--app-border-width) solid transparent;
  border-radius: var(--app-radius-md);
  cursor: pointer;
  transition: background var(--app-motion-fast) var(--app-ease-standard),
    border-color var(--app-motion-fast) var(--app-ease-standard);
}

.notice-list__item:hover {
  border-color: var(--app-color-border);
  background: var(--app-color-surface-soft);
}

.notice-list__head {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

.notice-list__dot {
  flex: none;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--app-color-primary);
}

.notice-list__dot--read {
  background: #e3eae4;
}

.notice-list__item--unread .notice-list__title {
  font-weight: 650;
}

.notice-list__tag {
  flex: none;
  padding: 1px 8px;
  border-radius: var(--app-radius-pill);
  font-size: var(--app-font-size-xs);
}

.notice-list__tag--policy {
  color: #54707a;
  background: #edf3f5;
}

.notice-list__tag--school {
  color: var(--app-color-primary-strong);
  background: #eef6ea;
}

.notice-list__tag--exam {
  color: #8d6a4f;
  background: #f7f1e8;
}

.notice-list__title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  font-size: var(--app-font-size-sm);
  font-weight: 600;
  color: var(--app-color-text);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.notice-list__time {
  flex: none;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.notice-list__summary {
  margin-top: var(--app-space-1);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-secondary);
}

.notice-list__school {
  margin-top: var(--app-space-1);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.notice-page__pager {
  display: flex;
  justify-content: center;
  margin-top: var(--app-space-4);
}

.notice-page__detail-loading {
  padding: var(--app-space-6);
  text-align: center;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
}

.notice-detail__meta {
  display: flex;
  gap: var(--app-space-3);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.notice-detail__summary {
  margin-top: var(--app-space-3);
  padding: var(--app-space-3);
  border-radius: var(--app-radius-sm);
  background: var(--app-color-surface-soft);
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.notice-detail__content {
  margin-top: var(--app-space-4);
  font-size: var(--app-font-size-sm);
  line-height: 1.9;
  color: var(--app-color-text);
  white-space: pre-wrap;
}

.notice-detail__source {
  margin-top: var(--app-space-4);
  padding-top: var(--app-space-3);
  border-top: var(--app-border-width) solid var(--app-color-border);
  font-size: var(--app-font-size-sm);
}
</style>
