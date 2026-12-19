<template>
  <el-container class="layout" :class="{ 'layout--sidebar-collapsed': sidebarCollapsed }">
<el-header class="layout__header" height="64px">
      <div class="layout__brand">
        <button
          type="button"
          class="layout__mobile-menu"
          aria-label="打开学习导航"
          @click="navDrawerVisible = true"
        >
          <span></span><span></span><span></span>
        </button>
        <span class="layout__brand-mark" aria-hidden="true">研</span>
        <span class="layout__brand-text">
          <span class="layout__title">考研 AI 导学系统</span>
          <span class="layout__role-tag">学生学习台</span>
        </span>
      </div>

      <div class="layout__user">
        <!-- 通知入口：进入主布局只拉一次未读数，列表等打开抽屉再拉（契约 7.1） -->
        <NotificationBell @open="drawerVisible = true" />
        <span class="layout__account">
          <span class="layout__avatar" aria-hidden="true">{{ accountInitial }}</span>
          <span class="layout__user-name" :title="displayName">{{ displayName }}</span>
        </span>
        <el-button
          class="layout__logout"
          link
          type="primary"
          :loading="loggingOut"
          @click="handleLogout"
        >
          退出登录
        </el-button>
      </div>
    </el-header>

    <el-container class="layout__body">
      <el-aside class="layout__aside" :width="sidebarCollapsed ? '76px' : '232px'">
        <div class="layout__aside-head">
          <span v-if="!sidebarCollapsed" class="layout__aside-title">学习空间</span>
          <button
            type="button"
            class="layout__sidebar-toggle"
            :aria-label="sidebarCollapsed ? '展开侧边栏' : '收起侧边栏'"
            :title="sidebarCollapsed ? '展开侧边栏' : '收起侧边栏'"
            @click="toggleSidebar"
          >
            {{ sidebarCollapsed ? '›' : '‹' }}
          </button>
        </div>

        <nav class="layout__side-nav" aria-label="主导航">
          <button
            v-for="item in sidebarNavItems"
            :key="item.path"
            type="button"
            :class="{ 'is-active': activeSection === item.section }"
            :title="item.label"
            @click="go(item.path)"
          >
            <span class="layout__side-mark" aria-hidden="true">{{ item.mark }}</span>
            <span v-if="!sidebarCollapsed" class="layout__side-label">{{ item.label }}</span>
          </button>
        </nav>
      </el-aside>

      <div class="layout__page">
        <div v-if="contextNavItems.length" class="layout__context-bar">
          <nav class="layout__context-nav" :aria-label="`${activeSectionLabel}子导航`">
            <button
              v-for="item in contextNavItems"
              :key="item.path"
              type="button"
              :class="{ 'is-active': isDrawerActive(item.path) }"
              @click="go(item.path)"
            >
              {{ item.label }}
            </button>
          </nav>
        </div>

        <el-main class="layout__main">
          <div class="layout__content">
            <router-view />
          </div>
        </el-main>
      </div>
    </el-container>

    <el-drawer
      v-model="navDrawerVisible"
      direction="ltr"
      size="min(310px, 86vw)"
      class="layout__nav-drawer"
      title="学习导航"
    >
      <nav class="layout__drawer-nav" aria-label="全部学习入口">
        <button
          v-for="item in drawerNavItems"
          :key="item.path"
          type="button"
          :class="{ 'is-active': isDrawerActive(item.path) }"
          @click="go(item.path)"
        >
          {{ item.label }}
        </button>
      </nav>
    </el-drawer>

    <nav class="layout__bottom-nav" aria-label="主要导航">
      <button
        v-for="item in bottomNavItems"
        :key="item.path"
        type="button"
        :class="{ 'is-active': activeSection === item.section }"
        @click="go(item.path)"
      >
        <span class="layout__bottom-mark" aria-hidden="true">{{ item.mark }}</span>
        <span>{{ item.label }}</span>
      </button>
    </nav>

    <!-- 全局桌宠：只在这里挂一次，router-view 之外，路由切换不重建 -->
    <PersonaPet v-if="showPersonaPet" />
    <NotificationDrawer v-model="drawerVisible" />
  </el-container>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { useNotificationStore } from '../stores/notification'
import { usePersonaStore } from '../stores/persona'
import { usePermission } from '../../shared/utils/permission'
import { PERMISSIONS } from '../../shared/constants/permissions'
import {
  INTERVIEW_PERMISSION,
  MOCK_PERMISSION,
  TODAY_PERMISSION,
} from '../router/access'
import NotificationBell from '../../features/notification/components/NotificationBell.vue'
import NotificationDrawer from '../../features/notification/components/NotificationDrawer.vue'
import PersonaPet from '../../features/persona/components/PersonaPet.vue'
import type { NotificationCreatedEvent } from '../../features/notification/types'
import {
  maybeAutoSpeakReminder,
  resetSpeechCoordinator,
} from '../../features/persona/lib/speechCoordinator'
import { TOKEN_STORAGE_KEY } from '../../shared/api/request'
import { getChatPort, setChatPort } from '../stores/chat'
import { createRealtimeChatClient } from '../../features/chat/realtimeClient'
import { isNotificationMockEnabled } from '../../features/notification/notification.mock'
import {
  bindNotificationRealtime,
  createWindowRealtimeSource,
  NOTIFICATION_REALTIME_EVENT,
} from '../../features/notification/realtime/notificationRealtime'
import {
  createNotificationMockRealtime,
  type NotificationMockRealtime,
} from '../../features/notification/realtime/notificationRealtime.mock'

const router = useRouter()
const route = useRoute()
const activeSection = computed(() => {
  if (route.path.startsWith('/practice')) return 'practice'
  if (route.path.startsWith('/report')) return 'report'
  if (route.path.startsWith('/learn/qa')) return 'qa'
  if (route.path.startsWith('/learn/docs')) return 'docs'
  if (route.path.startsWith('/notices')) return 'notices'
  if (route.path === '/me' || route.path.startsWith('/persona')) return 'me'
  return 'today'
})
const authStore = useAuthStore()
const notificationStore = useNotificationStore()
const personaStore = usePersonaStore()
const { hasAnyPermission, hasPermission } = usePermission()
const STUDENT_RETURN_PATH_KEY = 'student_return_path'

/**
 * 桌宠显隐：
 * - 有 persona:view 权限才挂；
 * - 完整 AI 伴学页隐藏，避免同屏两个数字人；
 * - 用户点过「暂时隐藏」后本次不再出现（菜单入口仍可进完整页）。
 * 登录页/后台不在 MainLayout 下，天然不会出现。
 */
const showPersonaPet = computed(
  () =>
    hasPermission(PERMISSIONS.PERSONA_VIEW)
    && !personaStore.petHidden
    && route.name !== 'Persona',
)

/**
 * 管理后台入口所需权限码（数组为「或」逻辑）。
 * 与 router meta 中 /admin 的权限要求（admin:user:list）保持一致，
 * 额外带上 admin:role:list，使仅具备角色管理权限的账号也能看到入口。
 */
const ADMIN_MENU_PERMISSIONS: string[] = ['admin:user:list', 'admin:role:list']

/** 右上角展示名：优先昵称，其次用户名 */
const displayName = computed(() => authStore.nickname || authStore.username || '未登录')
const accountInitial = computed(() => displayName.value.trim().charAt(0).toUpperCase() || '学')

/** 退出请求进行中标记，防止重复点击 */
const loggingOut = ref(false)
const navDrawerVisible = ref(false)
const SIDEBAR_COLLAPSED_KEY = 'kaoyan_sidebar_collapsed'
const sidebarCollapsed = ref(
  typeof window !== 'undefined'
  && window.localStorage.getItem(SIDEBAR_COLLAPSED_KEY) === '1',
)

function toggleSidebar(): void {
  sidebarCollapsed.value = !sidebarCollapsed.value
  window.localStorage.setItem(SIDEBAR_COLLAPSED_KEY, sidebarCollapsed.value ? '1' : '0')
}

interface MobileNavItem {
  path: string
  label: string
  mark: string
  section: string
}

const practiceLandingPath = computed(() => {
  if (hasPermission(PERMISSIONS.QUESTION_VIEW)) return '/practice'
  if (hasPermission(MOCK_PERMISSION)) return '/practice/mock'
  if (hasPermission(INTERVIEW_PERMISSION)) return '/practice/interview'
  return ''
})

const sidebarNavItems = computed<MobileNavItem[]>(() => {
  const items: MobileNavItem[] = []
  if (hasPermission(TODAY_PERMISSION)) {
    items.push({ path: '/today', label: '今日', mark: '今', section: 'today' })
  }
  items.push({ path: '/learn/qa', label: '答疑', mark: '问', section: 'qa' })
  items.push({ path: '/learn/docs', label: '资料', mark: '资', section: 'docs' })
  if (practiceLandingPath.value) {
    items.push({ path: practiceLandingPath.value, label: '练习', mark: '练', section: 'practice' })
  }
  items.push({ path: '/report', label: '报告', mark: '报', section: 'report' })
  if (hasPermission(PERMISSIONS.NOTICE_VIEW)) {
    items.push({ path: '/notices', label: '资讯', mark: '讯', section: 'notices' })
  }
  items.push({ path: '/me', label: '我', mark: '我', section: 'me' })
  if (hasAnyPermission(ADMIN_MENU_PERMISSIONS)) {
    items.push({ path: '/admin/dashboard', label: '管理后台', mark: '管', section: 'admin' })
  }
  return items
})

const contextNavItems = computed<MobileNavItem[]>(() => {
  const items: MobileNavItem[] = []
  if (activeSection.value === 'practice') {
    if (hasPermission(PERMISSIONS.QUESTION_VIEW)) {
      items.push({ path: '/practice', label: '刷题', mark: '刷', section: 'practice' })
    }
    items.push({ path: '/practice/wrong', label: '错题本', mark: '错', section: 'practice' })
    if (hasPermission(MOCK_PERMISSION)) {
      items.push({ path: '/practice/mock', label: '模考', mark: '模', section: 'practice' })
    }
    if (hasPermission(INTERVIEW_PERMISSION)) {
      items.push({ path: '/practice/interview', label: '复试训练', mark: '面', section: 'practice' })
    }
  }
  if (activeSection.value === 'report') {
    items.push({ path: '/report', label: '报告概览', mark: '报', section: 'report' })
    if (hasPermission(PERMISSIONS.SCHOOL_VIEW)) {
      items.push({ path: '/report/schools', label: '择校对比', mark: '校', section: 'report' })
    }
  }
  return items
})

const activeSectionLabel = computed(
  () => sidebarNavItems.value.find((item) => item.section === activeSection.value)?.label ?? '',
)

const drawerNavItems = computed<Array<Omit<MobileNavItem, 'mark'>>>(() => {
  const items: Array<Omit<MobileNavItem, 'mark'>> = []
  if (hasPermission(TODAY_PERMISSION)) items.push({ path: '/today', label: '今日', section: 'today' })
  items.push({ path: '/learn/qa', label: 'AI 答疑', section: 'qa' })
  items.push({ path: '/learn/docs', label: '资料搜索', section: 'docs' })
  if (hasPermission(PERMISSIONS.QUESTION_VIEW)) {
    items.push({ path: '/practice', label: '刷题练习', section: 'practice' })
    items.push({ path: '/practice/wrong', label: '错题本', section: 'practice' })
  }
  if (hasPermission(MOCK_PERMISSION)) items.push({ path: '/practice/mock', label: '模拟考试', section: 'practice' })
  if (hasPermission(INTERVIEW_PERMISSION)) {
    items.push({ path: '/practice/interview', label: '复试训练', section: 'practice' })
  }
  items.push({ path: '/report', label: '学习报告', section: 'report' })
  if (hasPermission(PERMISSIONS.SCHOOL_VIEW)) {
    items.push({ path: '/report/schools', label: '择校对比', section: 'report' })
  }
  if (hasPermission(PERMISSIONS.NOTICE_VIEW)) {
    items.push({ path: '/notices', label: '资讯提醒', section: 'notices' })
  }
  items.push({ path: '/me', label: '我的', section: 'me' })
  if (hasAnyPermission(ADMIN_MENU_PERMISSIONS)) {
    items.push({ path: '/admin/dashboard', label: '管理后台', section: 'admin' })
  }
  return items
})

const bottomNavItems = computed<MobileNavItem[]>(() => {
  const items: MobileNavItem[] = []
  if (hasPermission(TODAY_PERMISSION)) {
    items.push({ path: '/today', label: '今日', mark: '今', section: 'today' })
  }
  items.push({ path: '/learn/qa', label: '答疑', mark: '问', section: 'qa' })
  const practicePath = practiceLandingPath.value
  if (practicePath) {
    items.push({ path: practicePath, label: '练习', mark: '练', section: 'practice' })
  }
  items.push({ path: '/report', label: '报告', mark: '报', section: 'report' })
  items.push({ path: '/me', label: '我的', mark: '我', section: 'me' })
  return items
})

function go(path: string): void {
  navDrawerVisible.value = false
  if (path.startsWith('/admin')) rememberStudentPath()
  if (route.path !== path) void router.push(path)
}

function isDrawerActive(path: string): boolean {
  if (path === '/practice') {
    return route.path === '/practice'
      || route.path.startsWith('/practice/question/')
      || route.path.startsWith('/practice/bank/')
  }
  if (path === '/practice/mock') return route.path.startsWith('/practice/mock')
  if (path === '/practice/interview') return route.path.startsWith('/practice/interview')
  if (path === '/report') return route.path === '/report'
  if (path === '/report/schools') return route.path.startsWith('/report/schools')
  return route.path === path
}

/** 通知抽屉显隐：由铃铛打开，抽屉自己负责拉列表 */
const drawerVisible = ref(false)

/** 进入后台前记录学生端位置，回来时恢复原页面，避免掉回默认页丢失当前上下文 */
function rememberStudentPath(): void {
  if (!route.path.startsWith('/admin')) {
    sessionStorage.setItem(STUDENT_RETURN_PATH_KEY, route.fullPath)
  }
}

/** Mock 实时推送实例：只在开发环境 + 开关打开时创建，卸载时必须 stop */
let mockRealtime: NotificationMockRealtime | null = null
/** 真实事件的解绑函数（当前由单连接 owner 往 window 事件里投递，本组件不建连） */
let unbindRealtime: (() => void) | null = null

/** 所有通知只经这里进入通知 Store 与数字人，保证真实/Mock 两条来源一致。 */
function handleNotificationCreated(event: NotificationCreatedEvent): void {
  const accepted = notificationStore.applyNotificationCreated(event)
  if (!accepted) return
  const reminder = personaStore.acceptReminder(event.data.notification)
  if (reminder) maybeAutoSpeakReminder(reminder)
}

/**
 * 进入主布局只做三件事：
 * 1. 拉一次未读数（契约 7.1，不轮询）；
 * 2. 开了通知 Mock 就启动模拟推送；
 * 3. 订阅全局实时事件源，为"聊天连接提升为全局连接"留好入口——这里不新建第二条 WebSocket。
 */
onMounted(() => {
  if (hasPermission(PERMISSIONS.PERSONA_VIEW)) {
    // 桌宠可能因路由或隐藏状态不挂载，但通知播报仍需要数字人设置。
    void personaStore.loadOverview()
  }
  if (!hasPermission(PERMISSIONS.NOTIFICATION_VIEW)) return

  // 学生端主布局成为实时连接 owner：聊天页复用同一条连接，
  // notification.created 经 window 事件转发给通知 Store 与桌宠。
  if (localStorage.getItem(TOKEN_STORAGE_KEY)) {
    // MainLayout 比子路由先挂载：由这里创建并持有本会话唯一的实时端口，
    // ChatPage 之后复用同一个对象，不重复建连。
    setChatPort(createRealtimeChatClient())
  }
  const port = getChatPort()
  if (port.kind === 'realtime' && port.connect) {
    port.connect((message) => {
      if (message.type !== 'notification.created') return
      window.dispatchEvent(new CustomEvent(NOTIFICATION_REALTIME_EVENT, { detail: message }))
    })
  }

  void notificationStore.loadUnreadCount()

  unbindRealtime = bindNotificationRealtime(createWindowRealtimeSource(), {
    onCreated: handleNotificationCreated,
  })

  if (isNotificationMockEnabled()) {
    mockRealtime = createNotificationMockRealtime({
      onCreated: handleNotificationCreated,
      nextUnreadCount: () => notificationStore.unreadCount + 1,
    })
    mockRealtime.start()
  }
})

onBeforeUnmount(() => {
  mockRealtime?.stop()
  mockRealtime = null
  unbindRealtime?.()
  unbindRealtime = null
  getChatPort().dispose?.()
  resetSpeechCoordinator()
})

/** 退出登录：调 /auth/logout，无论成败都清本地登录态，然后回登录页 */
async function handleLogout(): Promise<void> {
  if (loggingOut.value) return
  loggingOut.value = true
  try {
    await authStore.logout()
  } finally {
    loggingOut.value = false
  }
  // 换账号必须清通知，否则角标会带着上一个人的未读数进登录页
  notificationStore.reset()
  // 数字人同样要清：模式、打卡概览、待填草稿都不能跨账号残留
  resetSpeechCoordinator()
  personaStore.reset()
  getChatPort().dispose?.()
  await router.replace({ name: 'Login' })
}
</script>

<style scoped>
.layout {
  min-height: 100vh;
  background: #ffffff;
}

.layout__mobile-menu,
.layout__bottom-nav {
  display: none;
}

.layout__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-6);
  flex: none;
  padding: 0 var(--app-space-6);
  border-bottom: 1px solid var(--app-color-border);
  background: rgb(255 255 255 / 94%);
  backdrop-filter: blur(14px);
  box-shadow: 0 4px 20px rgb(37 57 44 / 5%);
}

.layout__brand {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.layout__brand-mark {
  display: grid;
  width: 36px;
  height: 36px;
  flex: none;
  place-items: center;
  border-radius: 11px;
  color: #fff;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.04em;
  background: var(--app-gradient-brand);
  box-shadow: 0 9px 22px rgb(65 112 72 / 24%);
}

.layout__brand-text {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.layout__title {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.01em;
  color: var(--app-color-text);
}

.layout__role-tag {
  padding: 2px 8px;
  border: 1px solid color-mix(in srgb, var(--app-color-primary) 20%, #fff);
  border-radius: 999px;
  font-size: 11px;
  line-height: 18px;
  color: var(--app-color-primary);
  background: #ffffff;
  box-shadow: 0 3px 10px rgb(37 57 44 / 6%);
}

.layout__user {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.layout__account {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.layout__avatar {
  display: grid;
  width: 30px;
  height: 30px;
  flex: none;
  place-items: center;
  border-radius: 50%;
  font-size: 12px;
  font-weight: 650;
  color: var(--app-color-primary-strong);
  background: linear-gradient(145deg, #edf7e8 0%, #d9edc4 100%);
  box-shadow: 0 4px 12px rgb(101 168 111 / 12%);
}

.layout__user-name {
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-regular);
}

.layout__logout {
  flex: none;
}

.layout__body {
  min-height: 0;
}

.layout__aside {
  display: flex;
  min-height: 0;
  flex: 0 0 232px;
  flex-direction: column;
  padding: 14px 12px 18px;
  overflow: hidden;
  border-right: 1px solid var(--app-color-border);
  background: #fbfdfb;
  transition:
    width var(--app-motion-base) var(--app-ease-standard),
    flex-basis var(--app-motion-base) var(--app-ease-standard),
    padding var(--app-motion-base) var(--app-ease-standard);
}

.layout--sidebar-collapsed .layout__aside {
  flex-basis: 76px;
  padding-inline: 10px;
}

.layout__aside-head {
  display: flex;
  min-height: 38px;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.layout--sidebar-collapsed .layout__aside-head {
  justify-content: center;
}

.layout__aside-title {
  margin-left: 8px;
  color: var(--app-color-text-muted);
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.12em;
  white-space: nowrap;
}

.layout__sidebar-toggle {
  display: grid;
  width: 30px;
  height: 30px;
  flex: none;
  place-items: center;
  padding: 0;
  border: 1px solid var(--app-color-border);
  border-radius: 10px;
  color: var(--app-color-text-muted);
  font-size: 22px;
  line-height: 1;
  background: #ffffff;
  cursor: pointer;
  transition:
    color var(--app-motion-fast) var(--app-ease-standard),
    border-color var(--app-motion-fast) var(--app-ease-standard),
    background-color var(--app-motion-fast) var(--app-ease-standard);
}

.layout__sidebar-toggle:hover {
  border-color: var(--app-color-primary);
  color: var(--app-color-primary-strong);
  background: #edf7e8;
}

.layout__side-nav {
  display: flex;
  min-height: 0;
  flex: 1;
  flex-direction: column;
  gap: 5px;
}

.layout__side-nav button {
  display: flex;
  width: 100%;
  min-height: 46px;
  align-items: center;
  gap: 11px;
  padding: 0 12px;
  border: 0;
  border-radius: 13px;
  color: var(--app-color-text-secondary);
  font: inherit;
  text-align: left;
  background: transparent;
  cursor: pointer;
  transition:
    color var(--app-motion-fast) var(--app-ease-standard),
    background-color var(--app-motion-fast) var(--app-ease-standard);
}

.layout--sidebar-collapsed .layout__side-nav button {
  justify-content: center;
  padding: 0;
}

.layout__side-nav button:hover {
  color: var(--app-color-text);
  background: #f1f6f1;
}

.layout__side-nav button.is-active {
  color: var(--app-color-primary-strong);
  font-weight: 650;
  background: linear-gradient(90deg, #e8f4e3 0%, #f5faf2 100%);
  box-shadow: inset 3px 0 0 var(--app-color-primary);
}

.layout__side-mark {
  display: grid;
  width: 28px;
  height: 28px;
  flex: none;
  place-items: center;
  border-radius: 9px;
  color: var(--app-color-text-muted);
  font-size: 12px;
  font-weight: 700;
  background: #e9efec;
}

.layout__side-nav button.is-active .layout__side-mark {
  color: #ffffff;
  background: var(--app-color-primary);
}

.layout__side-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.layout__page {
  display: flex;
  min-width: 0;
  min-height: 0;
  flex: 1;
  flex-direction: column;
}

.layout__context-bar {
  display: flex;
  flex: none;
  justify-content: center;
  padding: 0 var(--app-page-gutter);
  border-bottom: 1px solid var(--app-color-border);
  background: #fbfdfb;
}

.layout__context-nav {
  display: flex;
  width: min(100%, var(--app-content-max));
  align-items: center;
  gap: 4px;
  overflow-x: auto;
  scrollbar-width: none;
}

.layout__context-nav::-webkit-scrollbar {
  display: none;
}

.layout__context-nav button {
  position: relative;
  min-height: 46px;
  padding: 0 14px;
  border: 0;
  color: var(--app-color-text-muted);
  font: inherit;
  white-space: nowrap;
  background: transparent;
  cursor: pointer;
}

.layout__context-nav button:hover,
.layout__context-nav button.is-active {
  color: var(--app-color-primary-strong);
}

.layout__context-nav button.is-active {
  font-weight: 650;
}

.layout__context-nav button.is-active::after {
  position: absolute;
  right: 14px;
  bottom: 0;
  left: 14px;
  height: 3px;
  border-radius: 3px 3px 0 0;
  background: var(--app-color-primary);
  content: '';
}

.layout__main {
  flex: 1;
  min-width: 0;
  padding: var(--app-page-gutter);
  background: #ffffff;
}

.layout__content {
  width: 100%;
  max-width: var(--app-content-max);
  margin: 0 auto;
}

.layout__drawer-nav {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.layout__drawer-nav button {
  min-height: 48px;
  padding: 0 14px;
  border: 0;
  border-radius: 12px;
  color: var(--app-color-text-secondary);
  text-align: left;
  background: transparent;
  cursor: pointer;
}

.layout__drawer-nav button:hover,
.layout__drawer-nav button.is-active {
  color: var(--app-color-primary-strong);
  font-weight: 650;
  background: var(--app-color-surface-soft);
}

/* 平板和窄桌面：主导航收进抽屉，内容区保持完整宽度。 */
@media (max-width: 1040px) {
  .layout__aside {
    display: none;
  }

  .layout__mobile-menu {
    display: inline-flex;
    width: 40px;
    height: 40px;
    flex: none;
    align-items: center;
    justify-content: center;
    flex-direction: column;
    gap: 4px;
    padding: 0;
    border: 0;
    border-radius: 10px;
    background: transparent;
    cursor: pointer;
  }

  .layout__mobile-menu span {
    width: 18px;
    height: 2px;
    border-radius: 2px;
    background: var(--app-color-text-secondary);
  }
}

/* 手机端：底部只保留 4～5 个高频入口。 */
@media (max-width: 768px) {
  .layout__header {
    position: sticky;
    z-index: 40;
    top: 0;
    height: 56px !important;
    padding: 0 12px;
  }

  .layout__brand {
    gap: 9px;
  }

  .layout__brand-mark {
    width: 32px;
    height: 32px;
    border-radius: 10px;
    font-size: 13px;
  }

  .layout__brand-text {
    display: block;
  }

  .layout__role-tag {
    display: none;
  }

  .layout__main {
    padding: 16px 14px calc(82px + env(safe-area-inset-bottom));
  }

  .layout__context-bar {
    padding: 0 8px;
  }

  .layout__title {
    font-size: 14px;
  }

  .layout__user {
    gap: 7px;
  }

  .layout__account {
    display: none;
  }

  .layout__logout {
    min-height: 40px;
    padding-inline: 6px !important;
  }

  .layout__bottom-nav {
    position: fixed;
    z-index: 45;
    right: 0;
    bottom: 0;
    left: 0;
    display: grid;
    grid-auto-columns: minmax(0, 1fr);
    grid-auto-flow: column;
    padding: 7px 8px calc(7px + env(safe-area-inset-bottom));
    border-top: 1px solid var(--app-color-border);
    background: rgb(255 255 255 / 96%);
    box-shadow: 0 -8px 24px rgb(37 57 44 / 8%);
    backdrop-filter: blur(14px);
  }

  .layout__bottom-nav button {
    display: flex;
    min-width: 0;
    min-height: 52px;
    align-items: center;
    justify-content: center;
    flex-direction: column;
    gap: 3px;
    padding: 3px 2px;
    border: 0;
    border-radius: 12px;
    color: var(--app-color-text-muted);
    font-size: 11px;
    background: transparent;
    cursor: pointer;
  }

  .layout__bottom-nav button.is-active {
    color: var(--app-color-primary-strong);
    font-weight: 650;
    background: var(--app-color-surface-soft);
  }

  .layout__bottom-mark {
    display: grid;
    width: 24px;
    height: 24px;
    place-items: center;
    border-radius: 8px;
    color: #fff;
    font-size: 12px;
    font-weight: 700;
    background: #aebfc4;
  }

  .layout__bottom-nav button.is-active .layout__bottom-mark {
    background: var(--app-color-primary);
  }
}

@media (max-width: 480px) {
  .layout__logout {
    margin-left: 0 !important;
  }
}
</style>
