<template>
  <el-container class="layout">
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
      <el-aside class="layout__aside" :width="`${APP_SIDEBAR_WIDTH}px`">
        <p class="layout__nav-caption">学习空间</p>
        <!-- 当前菜单按路由高亮：默认值随 route.path 变化，刷新后也能保持 -->
        <el-menu router :default-active="activeMenu" class="layout__menu">
          <DynamicMenuItems
            :items="menuTree"
            variant="student"
            @select="handleMenuSelect"
          />
        </el-menu>

        <div class="layout__aside-foot">
          <span class="layout__aside-foot-dot" aria-hidden="true"></span>
          学习数据仅对当前账号可见
        </div>
      </el-aside>

      <el-main class="layout__main">
        <router-view />
      </el-main>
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
import NotificationBell from '../../features/notification/components/NotificationBell.vue'
import NotificationDrawer from '../../features/notification/components/NotificationDrawer.vue'
import PersonaPet from '../../features/persona/components/PersonaPet.vue'
import DynamicMenuItems from '../../features/system/components/DynamicMenuItems.vue'
import { fetchMyMenus } from '../../features/system/api/menu.api'
import type { MenuNode } from '../../features/admin/api/admin.types'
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

/** 侧边栏当前项：详情路由归并到可点击的一级/二级菜单。 */
const activeMenu = computed(() => {
  if (activeSection.value === 'practice') {
    if (route.path === '/practice/wrong') return '/practice/wrong'
    if (route.path.startsWith('/practice/mock')) return '/practice/mock'
    if (route.path.startsWith('/practice/interview')) return '/practice/interview'
    return '/practice'
  }
  if (activeSection.value === 'report' && route.path.startsWith('/report/schools')) {
    return '/report/schools'
  }
  return route.path
})
const authStore = useAuthStore()
const notificationStore = useNotificationStore()
const personaStore = usePersonaStore()
const { hasPermission } = usePermission()
const APP_SIDEBAR_WIDTH = 232
const STUDENT_RETURN_PATH_KEY = 'student_return_path'
const menuTree = ref<MenuNode[]>([])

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

/** 右上角展示名：优先昵称，其次用户名 */
const displayName = computed(() => authStore.nickname || authStore.username || '未登录')
const accountInitial = computed(() => displayName.value.trim().charAt(0).toUpperCase() || '学')

/** 退出请求进行中标记，防止重复点击 */
const loggingOut = ref(false)
const navDrawerVisible = ref(false)

interface MobileNavItem {
  path: string
  label: string
  mark: string
  section: string
}

function flattenMenus(items: MenuNode[]): MenuNode[] {
  return items.flatMap((item) => item.menuType === 'GROUP'
    ? flattenMenus(item.children)
    : item.path ? [item] : [])
}

function sectionOf(path: string): string {
  if (path.startsWith('/practice')) return 'practice'
  if (path.startsWith('/report')) return 'report'
  if (path.startsWith('/learn/qa')) return 'qa'
  if (path.startsWith('/learn/docs')) return 'docs'
  if (path.startsWith('/notices')) return 'notices'
  if (path === '/me' || path.startsWith('/persona')) return 'me'
  return 'today'
}

const menuLeaves = computed(() => flattenMenus(menuTree.value))

const drawerNavItems = computed<Array<Omit<MobileNavItem, 'mark'>>>(() => {
  return menuLeaves.value
    .filter((item) => !item.path?.startsWith('/admin'))
    .map((item) => ({
      path: item.path as string,
      label: item.title,
      section: sectionOf(item.path as string),
    }))
})

const bottomNavItems = computed<MobileNavItem[]>(() => {
  const definitions: Array<[string, string, string]> = [
    ['today', '今日', '今'],
    ['qa', '答疑', '问'],
    ['practice', '练习', '练'],
    ['report', '报告', '报'],
    ['me', '我的', '我'],
  ]
  return definitions.flatMap(([section, label, mark]) => {
    const candidates = menuLeaves.value.filter(
      (item) => !item.path?.startsWith('/admin') && sectionOf(item.path as string) === section,
    )
    const preferred = candidates.find((item) => item.path === `/practice` || item.path === `/report`)
      ?? candidates[0]
    return preferred?.path
      ? [{ path: preferred.path, label, mark, section }]
      : []
  })
})

function go(path: string): void {
  navDrawerVisible.value = false
  if (route.path !== path) void router.push(path)
}

async function loadMenus(): Promise<void> {
  try {
    menuTree.value = await fetchMyMenus('USER')
  } catch {
    // 统一请求层负责提示；布局保持可用，不退回硬编码菜单造成“假动态”。
    menuTree.value = []
  }
}

function handleMenuSelect(item: MenuNode): void {
  if (item.path?.startsWith('/admin')) {
    rememberStudentPath()
  }
}

function isDrawerActive(path: string): boolean {
  if (path === '/practice') {
    return route.path === '/practice' || route.path.startsWith('/practice/question/')
  }
  if (path === '/practice/mock') return route.path.startsWith('/practice/mock')
  if (path === '/practice/interview') return route.path.startsWith('/practice/interview')
  if (path === '/report') return route.path === '/report'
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
  void loadMenus()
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
  flex: 0 0 var(--app-sidebar-width);
  flex-direction: column;
  padding: 20px 14px 18px;
  border-right: 1px solid var(--app-color-border);
  background: #ffffff;
  box-shadow: 6px 0 24px rgb(37 57 44 / 4%);
}

.layout__nav-caption {
  margin: 0 12px 10px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.12em;
  color: var(--app-color-text-muted);
}

.layout__menu {
  flex: 1;
  border-right: 0;
  background: transparent;
}

.layout__menu :deep(.el-menu-item) {
  height: 46px;
  margin: 4px 0;
  padding: 0 14px !important;
  border-radius: 14px;
  color: var(--app-color-text-secondary);
  line-height: 46px;
  transition:
    color var(--app-motion-fast) var(--app-ease-standard),
    background-color var(--app-motion-fast) var(--app-ease-standard);
}

.layout__menu :deep(.el-menu-item:hover) {
  color: var(--app-color-text);
  background: #f5f8f6;
}

.layout__menu :deep(.el-menu-item.is-active) {
  color: var(--app-color-primary-strong);
  font-weight: 650;
  background: linear-gradient(90deg, #edf7e8 0%, #f7fbf4 100%);
  box-shadow:
    inset 3px 0 0 var(--app-color-primary),
    0 5px 14px rgb(58 91 63 / 6%);
}

.layout__nav-dot {
  width: 7px;
  height: 7px;
  margin-right: 11px;
  flex: none;
  border-radius: 50%;
  background: #b9c9d0;
  transition:
    background-color var(--app-motion-fast) var(--app-ease-standard),
    box-shadow var(--app-motion-fast) var(--app-ease-standard);
}

.layout__menu :deep(.el-menu-item.is-active) .layout__nav-dot {
  background: var(--app-color-primary);
  box-shadow: 0 0 0 4px color-mix(in srgb, var(--app-color-primary) 12%, transparent);
}

.layout__admin-entry {
  margin-top: auto !important;
}

.layout__aside-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 16px 10px 0;
  padding-top: 14px;
  border-top: 1px solid var(--app-color-border);
  font-size: 11px;
  line-height: 1.6;
  color: var(--app-color-text-muted);
  background: #ffffff;
  border-radius: 10px;
}

.layout__aside-foot-dot {
  width: 6px;
  height: 6px;
  flex: none;
  border-radius: 50%;
  background: var(--app-color-success);
}

.layout__main {
  min-width: 0;
  padding: var(--app-page-gutter);
  background: #ffffff;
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

/* 手机端：侧栏改为抽屉，底部只保留 4～5 个高频入口；内容不再被横向菜单挤压。 */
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

  .layout__aside {
    display: none;
  }

  .layout__main {
    padding: 16px 14px calc(82px + env(safe-area-inset-bottom));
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
