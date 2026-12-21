<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAdminAuthStore } from '../../../app/stores/adminAuth'
import { useAuthStore } from '../../../app/stores/auth'
import DynamicMenuItems from '../../system/components/DynamicMenuItems.vue'
import { fetchCurrentAdminMenus } from '../../system/api/menu.api'
import type { MenuNode } from '../api/admin.types'

const router = useRouter()
const route = useRoute()
const adminAuthStore = useAdminAuthStore()
const authStore = useAuthStore()
const menuTree = ref<MenuNode[]>([])

const COLLAPSE_STORAGE_KEY = 'admin_sidebar_collapsed'
const STUDENT_RETURN_PATH_KEY = 'student_return_path'

/** 侧栏折叠：刷新后从 localStorage 恢复 */
const collapsed = ref(localStorage.getItem(COLLAPSE_STORAGE_KEY) === '1')
watch(collapsed, (value) => {
  localStorage.setItem(COLLAPSE_STORAGE_KEY, value ? '1' : '0')
})

/** 1024 以下自动折叠侧栏，仅在跨断点时触发 */
const NARROW_BREAKPOINT = 1024
let wasNarrow = window.innerWidth < NARROW_BREAKPOINT
function handleResize(): void {
  const narrow = window.innerWidth < NARROW_BREAKPOINT
  if (narrow === wasNarrow) return
  wasNarrow = narrow
  collapsed.value = narrow
}

onMounted(() => {
  collapsed.value = wasNarrow
  window.addEventListener('resize', handleResize)
  void loadMenus()
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
})

const visibleMenuItems = computed(() => flattenMenus(menuTree.value))

function flattenMenus(items: MenuNode[]): MenuNode[] {
  return items.flatMap((item) => item.menuType === 'GROUP'
    ? flattenMenus(item.children)
    : item.path ? [item] : [])
}

async function loadMenus(): Promise<void> {
  try {
    menuTree.value = await fetchCurrentAdminMenus()
  } catch {
    // 请求层统一反馈错误；空树比伪造静态菜单更易发现部署/数据库问题。
    menuTree.value = []
  }
}

/** 面包屑：后台 / 当前菜单名，未匹配菜单时退回路由 path */
const currentTitle = computed(() => {
  const item = visibleMenuItems.value
    .filter((menu) => menu.path)
    .sort((left, right) => (right.path?.length ?? 0) - (left.path?.length ?? 0))
    .find((menu) => menu.path === route.path || route.path.startsWith(`${menu.path}/`))
  return item?.title ?? (route.name ? String(route.name) : '')
})

const displayName = computed(
  () => adminAuthStore.nickname || adminAuthStore.username || '管理员',
)

const loggingOut = ref(false)
const hasStudentSession = computed(() => Boolean(authStore.token))

/** 只接受学生端站内路径，防止 query/storage 被篡改成后台循环跳转 */
function studentReturnTarget(): string {
  const saved = sessionStorage.getItem(STUDENT_RETURN_PATH_KEY)
  if (saved && saved.startsWith('/') && !saved.startsWith('/admin')) return saved
  return '/chat'
}

async function handleReturnStudent(): Promise<void> {
  if (!hasStudentSession.value) {
    ElMessage.info('当前浏览器没有学生登录态，请登录学生账号后继续')
  }
  await router.push(studentReturnTarget())
}

/**
 * 退出后台。
 *
 * <p>两种情况要区分：</p>
 * <ol>
 *   <li>独立的后台会话（sa_admin_token 与 sa_token 不同）：调 /auth/logout 吊销后台令牌，回后台登录页；</li>
 *   <li>与学生端共用同一个会话（学生账号凭 kb:view 这类后台能力直接进后台时就是这种）：
 *       绝不能调 /auth/logout，否则学生会话一起被吊销。只清本地后台视图，退回学生端原页面即可。</li>
 * </ol>
 */
async function handleLogout(): Promise<void> {
  if (loggingOut.value) return
  const sharedSession = Boolean(authStore.token) && authStore.token === adminAuthStore.token
  try {
    await ElMessageBox.confirm(
      sharedSession ? '退出后台视图并回到学生端？' : '退出后需要重新登录后台，确定退出？',
      '退出后台',
      {
        confirmButtonText: '退出',
        cancelButtonText: '取消',
        type: 'warning',
      },
    )
  } catch {
    return
  }

  loggingOut.value = true
  try {
    if (sharedSession) {
      adminAuthStore.clearAuth()
    } else {
      await adminAuthStore.logout()
    }
  } finally {
    loggingOut.value = false
  }
  ElMessage.success('已退出后台')
  if (sharedSession) {
    await router.replace(studentReturnTarget())
    return
  }
  void router.replace({ name: 'AdminLogin' })
}
</script>

<template>
  <el-container class="admin-layout">
    <el-header class="admin-layout__header" height="56px">
      <div class="admin-layout__bar">
        <button
          class="admin-layout__toggle"
          type="button"
          :title="collapsed ? '展开菜单' : '收起菜单'"
          @click="collapsed = !collapsed"
        >
          {{ collapsed ? '»' : '«' }}
        </button>

        <div class="admin-layout__brand">
          <span class="admin-layout__brand-dot"></span>
          <span class="admin-layout__brand-name">考研 AI 导学系统</span>
          <span class="admin-layout__brand-tag">后台管理</span>
        </div>

        <el-breadcrumb class="admin-layout__crumb" separator="/">
          <el-breadcrumb-item>后台</el-breadcrumb-item>
          <el-breadcrumb-item>{{ currentTitle }}</el-breadcrumb-item>
        </el-breadcrumb>

        <div class="admin-layout__user">
          <span class="admin-layout__user-name" :title="displayName">{{ displayName }}</span>
          <el-button link @click="handleReturnStudent">返回学生端</el-button>
          <el-button link type="danger" :loading="loggingOut" @click="handleLogout">
            退出后台
          </el-button>
        </div>
      </div>
    </el-header>

    <el-container class="admin-layout__body">
      <el-aside
        class="admin-layout__aside"
        :width="collapsed ? '64px' : '180px'"
      >
        <el-menu
          class="admin-layout__menu"
          router
          :default-active="route.path"
          :collapse="collapsed"
          :collapse-transition="false"
        >
          <DynamicMenuItems
            :items="menuTree"
            variant="admin"
          />
        </el-menu>

        <div v-if="!collapsed" class="admin-layout__aside-tip">
          仅展示当前账号有权限的菜单
        </div>
      </el-aside>

      <el-main class="admin-layout__main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.admin-layout {
  --admin-deep: #31573b;
  --admin-mid: #507f55;
  min-height: 100vh;
  background: #ffffff;
}

.admin-layout__header {
  padding: 0;
  background:
    radial-gradient(circle at 8% 50%, rgb(183 221 139 / 20%) 0%, transparent 24%),
    linear-gradient(100deg, var(--admin-deep) 0%, #3f6946 54%, #567f58 100%);
  color: #fff;
  box-shadow: 0 8px 24px rgb(53 83 55 / 18%);
  z-index: 10;
}

.admin-layout__bar {
  display: flex;
  align-items: center;
  gap: 16px;
  height: 100%;
  padding: 0 16px;
  min-width: 0;
}

.admin-layout__toggle {
  width: 44px;
  height: 44px;
  border: 1px solid rgba(255, 255, 255, 0.24);
  border-radius: 8px;
  background: transparent;
  color: rgba(255, 255, 255, 0.85);
  cursor: pointer;
  line-height: 1;
}

.admin-layout__toggle:hover {
  background: rgba(255, 255, 255, 0.1);
}

.admin-layout__brand {
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
}

.admin-layout__brand-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--app-color-accent);
}

.admin-layout__brand-name {
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.admin-layout__brand-tag {
  padding: 1px 8px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  border-radius: 10px;
  font-size: 11px;
  color: rgba(255, 255, 255, 0.75);
}

.admin-layout__crumb {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
}

/* 面包屑单行，空间不足时省略 */
.admin-layout__crumb :deep(.el-breadcrumb) {
  white-space: nowrap;
}

.admin-layout__crumb :deep(.el-breadcrumb__item) {
  white-space: nowrap;
}

.admin-layout__crumb :deep(.el-breadcrumb__inner),
.admin-layout__crumb :deep(.el-breadcrumb__separator) {
  color: rgba(255, 255, 255, 0.62);
}

.admin-layout__crumb :deep(.el-breadcrumb__item:last-child .el-breadcrumb__inner) {
  color: #fff;
  font-weight: 500;
}

.admin-layout__user {
  display: flex;
  align-items: center;
  gap: 10px;
  white-space: nowrap;
}

.admin-layout__user-name {
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  color: rgba(255, 255, 255, 0.86);
}

.admin-layout__user :deep(.el-button.is-link) {
  color: rgba(255, 255, 255, 0.78);
  min-height: 44px;
  padding: 0 8px;
}

.admin-layout__user :deep(.el-button.is-link.el-button--danger) {
  color: #f2a6a0;
}

.admin-layout__body {
  min-height: calc(100vh - 56px);
}

.admin-layout__aside {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  border-right: 1px solid var(--el-border-color-light);
  background: #ffffff;
  transition: width 0.2s ease;
  overflow: hidden;
}

.admin-layout__menu {
  border-right: none;
}

.admin-layout__menu-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  margin-right: 10px;
  border-radius: 2px;
  background: #b9c9d0;
}

.admin-layout__menu :deep(.el-menu-item.is-active) {
  background: linear-gradient(90deg, #e4f1d7, #f8fcf3);
  color: var(--admin-mid);
  box-shadow: inset 3px 0 0 var(--admin-mid);
}

.admin-layout__menu :deep(.el-menu-item.is-active) .admin-layout__menu-dot {
  background: var(--admin-mid);
}

.admin-layout__menu-label {
  font-size: 14px;
}

.admin-layout__aside-tip {
  padding: 12px 16px 20px;
  font-size: 11px;
  line-height: 1.7;
  color: var(--app-color-text-muted);
}

.admin-layout__main {
  padding: 20px 16px 32px;
  background: #ffffff;
}

/* 640 以下顶栏只留必要项 */
@media (max-width: 640px) {
  .admin-layout__bar {
    gap: 10px;
    padding: 0 10px;
  }

  .admin-layout__brand-tag,
  .admin-layout__crumb,
  .admin-layout__user-name {
    display: none;
  }
}
</style>

