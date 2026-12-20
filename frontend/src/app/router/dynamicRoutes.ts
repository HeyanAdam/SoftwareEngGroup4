import type { RouteRecordRaw, Router } from 'vue-router'
import type { MenuNode } from '../../features/admin/api/admin.types'

type ComponentLoader = NonNullable<RouteRecordRaw['component']>

interface MenuRouteDefinition {
  name: string
  component: ComponentLoader
}

/**
 * 数据库只保存稳定的 component 键，真正可加载的 Vue 组件仍必须由前端白名单注册。
 * 这既支持数据库驱动路由，也避免后端返回值被当成任意模块路径执行。
 */
const REGISTRY: Record<string, MenuRouteDefinition> = {
  today: { name: 'Today', component: () => import('../../features/today/TodayPage.vue') },
  'learn-qa': { name: 'LearnQA', component: () => import('../../features/chat/ChatPage.vue') },
  'learn-docs': { name: 'LearnDocs', component: () => import('../../features/search/SearchPage.vue') },
  practice: { name: 'PracticeHome', component: () => import('../../features/practice/PracticeHomePage.vue') },
  'wrong-book': { name: 'PracticeWrong', component: () => import('../../features/wrongbook/WrongBookPage.vue') },
  'mock-home': { name: 'PracticeMock', component: () => import('../../features/mockexam/MockExamHomePage.vue') },
  'interview-home': {
    name: 'PracticeInterview',
    component: () => import('../../features/interview/InterviewHomePage.vue'),
  },
  report: { name: 'Report', component: () => import('../../features/report/ReportPage.vue') },
  'school-list': { name: 'ReportSchools', component: () => import('../../features/school/SchoolListPage.vue') },
  notices: { name: 'Notices', component: () => import('../../features/noticecalendar/NoticePage.vue') },
  me: { name: 'Me', component: () => import('../../features/settings/StudySettingsPage.vue') },
  'admin-dashboard': {
    name: 'AdminDashboard',
    component: () => import('../../features/admin/dashboard/AdminDashboardPage.vue'),
  },
  'admin-users': {
    name: 'AdminUsers',
    component: () => import('../../features/admin/users/AdminUsersPage.vue'),
  },
  'admin-roles': {
    name: 'AdminRoles',
    component: () => import('../../features/admin/roles/AdminRolesPage.vue'),
  },
  'admin-permissions': {
    name: 'AdminPermissions',
    component: () => import('../../features/admin/permissions/AdminPermissionsPage.vue'),
  },
  'admin-logs': {
    name: 'AdminLogs',
    component: () => import('../../features/admin/login-logs/AdminLogsPage.vue'),
  },
  'admin-knowledge': {
    name: 'AdminKnowledge',
    component: () => import('../../features/admin/knowledge/AdminKnowledgePage.vue'),
  },
  'admin-notices': {
    name: 'AdminNotices',
    component: () => import('../../features/admin/notice/AdminNoticePage.vue'),
  },
  'admin-menus': {
    name: 'AdminMenus',
    component: () => import('../../features/admin/menus/AdminMenusPage.vue'),
  },
  'admin-dictionaries': {
    name: 'AdminDictionaries',
    component: () => import('../../features/admin/dictionaries/AdminDictionariesPage.vue'),
  },
}

let loadedUserToken = ''
let loadedAdminToken = ''
const removers: Record<'USER' | 'ADMIN', Map<string, () => void>> = {
  USER: new Map(),
  ADMIN: new Map(),
}

export function registerDynamicMenuRoutes(
  router: Router,
  scope: 'USER' | 'ADMIN',
  token: string,
  menus: MenuNode[],
): void {
  const cacheToken = scope === 'ADMIN' ? loadedAdminToken : loadedUserToken
  if (cacheToken === token) return

  if (cacheToken && cacheToken !== token) {
    for (const remove of removers[scope].values()) remove()
    removers[scope].clear()
  }

  const parentName = scope === 'ADMIN' ? 'AdminRoot' : 'UserRoot'
  const existing = new Set(router.getRoutes().map((route) => String(route.name ?? '')))
  for (const menu of flatten(menus)) {
    if (!menu.component || !menu.path || menu.path.startsWith('/admin') && scope === 'USER') continue
    const definition = REGISTRY[menu.component]
    if (!definition) {
      console.warn(`[menu] 未注册组件键：${menu.component}`)
      continue
    }
    if (existing.has(definition.name)) continue
    const childPath = scope === 'ADMIN'
      ? menu.path.replace(/^\/admin\/?/, '')
      : menu.path.replace(/^\//, '')
    const permissions = (menu.permissionCodes ?? '')
      .split(',')
      .map((code) => code.trim())
      .filter(Boolean)
    const remove = router.addRoute(parentName, {
      path: childPath,
      name: definition.name,
      component: definition.component,
      meta: {
        title: menu.title,
        permission: permissions.length > 1 ? permissions : permissions[0],
        adminScope: scope === 'ADMIN',
      },
    })
    removers[scope].set(definition.name, remove)
    existing.add(definition.name)
  }
  if (scope === 'ADMIN') loadedAdminToken = token
  else loadedUserToken = token
}

function flatten(items: MenuNode[]): MenuNode[] {
  return items.flatMap((item) => item.menuType === 'GROUP'
    ? flatten(item.children)
    : [item])
}
