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
        <ol class="calendar">
          <li v-for="node in calendar" :key="node.id" class="calendar__item">
            <div class="calendar__date">
              <span class="calendar__day">{{ formatDate(node.startDate) }}</span>
              <span v-if="node.endDate && node.endDate !== node.startDate" class="calendar__range">
                至 {{ formatDate(node.endDate) }}
              </span>
            </div>
            <div class="calendar__body">
              <div class="calendar__head">
                <span class="calendar__stage">{{ node.stage }}</span>
                <h3 class="calendar__title">{{ node.title }}</h3>
                <span v-if="leftDays(node.startDate) !== null" class="calendar__left" :class="leftClass(node.startDate)">
                  {{ leftText(node.startDate) }}
                </span>
              </div>
              <p v-if="node.content" class="calendar__content">{{ node.content }}</p>
            </div>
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
  daysUntil,
  formatDate,
  formatDateTime,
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

function leftDays(date: string | null): number | null {
  return daysUntil(date)
}

function leftText(date: string | null): string {
  const days = daysUntil(date)
  if (days === null) return ''
  if (days < 0) return '已结束'
  if (days === 0) return '就是今天'
  return `还有 ${days} 天`
}

function leftClass(date: string | null): string {
  const days = daysUntil(date)
  if (days === null) return ''
  if (days < 0) return 'calendar__left--past'
  if (days <= 7) return 'calendar__left--soon'
  return ''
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

.calendar {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  margin: 0;
  padding: 0;
  list-style: none;
}

.calendar__item {
  display: flex;
  gap: var(--app-space-4);
  padding: var(--app-space-3) var(--app-space-4);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-md);
  background: #fff;
}

.calendar__date {
  display: flex;
  flex: none;
  flex-direction: column;
  width: 96px;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.calendar__day {
  font-weight: 600;
  color: var(--app-color-text-secondary);
}

.calendar__body {
  flex: 1;
  min-width: 0;
}

.calendar__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2);
}

.calendar__stage {
  padding: 1px 8px;
  border-radius: var(--app-radius-pill);
  background: #eef6ea;
  color: var(--app-color-primary-strong);
  font-size: var(--app-font-size-xs);
}

.calendar__title {
  font-size: var(--app-font-size-sm);
  font-weight: 600;
  color: var(--app-color-text);
}

.calendar__left {
  margin-left: auto;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.calendar__left--soon {
  color: var(--app-color-warning);
}

.calendar__left--past {
  color: #a6b0a8;
}

.calendar__content {
  margin-top: var(--app-space-2);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-secondary);
  line-height: 1.8;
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
