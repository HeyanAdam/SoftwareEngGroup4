import { createMemoryHistory, createRouter, type RouteRecordRaw } from 'vue-router'
import { describe, expect, it } from 'vitest'
import { resolveDeepLink, DEEPLINK_FALLBACK, type DeepLink } from '../../../shared/deeplink'
import type { MenuNode } from '../../../features/admin/api/admin.types'
import { routes } from '../index'
import { registerDynamicMenuRoutes } from '../dynamicRoutes'

/**
 * 路由壳的路由表测试（《成员甲执行操作手册》§4.1 / §4.2）。
 *
 * 手册只要求 access.spec 覆盖落地页，但真正的风险在路由表本身：
 * 路径写了、组件没建，或者 deepLink 指过去 404，页面单独能开、链路走不通。
 * 所以这里直接对导出的 routes 做静态校验，再用内存路由验证解析结果。
 */

const studentShell = routes.find((record) => record.path === '/')
if (!studentShell) {
  throw new Error('路由表里找不到学生端根路由 /')
}
const children = (studentShell.children ?? []) as RouteRecordRaw[]
const childPaths = new Set(children.map((child) => child.path))

const router = createRouter({
  history: createMemoryHistory(),
  routes,
})
registerDynamicMenuRoutes(router, 'USER', 'route-test-token', [
  menu(1, 'today', '今日', '/today', 'today', 'today:view'),
  menu(2, 'qa', '答疑', '/learn/qa', 'learn-qa'),
  menu(3, 'docs', '资料', '/learn/docs', 'learn-docs'),
  menu(4, 'practice', '刷题', '/practice', 'practice', 'question:view'),
  menu(5, 'wrong', '错题本', '/practice/wrong', 'wrong-book'),
  menu(6, 'mock', '模考', '/practice/mock', 'mock-home', 'mock:view'),
  menu(7, 'interview', '复试训练', '/practice/interview', 'interview-home', 'interview:view'),
  menu(8, 'report', '报告', '/report', 'report'),
  menu(9, 'schools', '择校对比', '/report/schools', 'school-list', 'school:view'),
  menu(10, 'notices', '资讯提醒', '/notices', 'notices', 'notice:view'),
  menu(11, 'me', '我', '/me', 'me'),
])

function menu(
  id: number,
  menuKey: string,
  title: string,
  path: string,
  component: string,
  permissionCodes?: string,
): MenuNode {
  return {
    id,
    parentId: null,
    menuKey,
    title,
    path,
    component,
    icon: null,
    menuType: 'MENU',
    permissionCodes: permissionCodes ?? null,
    scope: 'USER',
    sortNo: id,
    children: [],
  }
}

/** 手册 §4.1 的 15 条主线路径 → 期望命中的路由名 */
const SHELL_ROUTES: Array<[path: string, name: string]> = [
  ['/today', 'Today'],
  ['/learn/qa', 'LearnQA'],
  ['/learn/docs', 'LearnDocs'],
  ['/learn/bank', 'LearnBank'],
  ['/learn/files', 'LearnFiles'],
  ['/practice', 'PracticeHome'],
  ['/practice/wrong', 'PracticeWrong'],
  ['/practice/question/1024', 'PracticeQuestion'],
  ['/practice/mock', 'PracticeMock'],
  ['/practice/mock/7', 'PracticeMockPaper'],
  ['/practice/mock/7/report', 'PracticeMockReport'],
  ['/practice/interview', 'PracticeInterview'],
  ['/practice/interview/88', 'PracticeInterviewSession'],
  ['/report', 'Report'],
  ['/report/schools/302', 'ReportSchoolDetail'],
  ['/me', 'Me'],
]

/** 手册 §4.2 的 7 条旧地址：必须能解析，且不许落到 NotFound */
const LEGACY_PATHS = [
  '/chat',
  '/search',
  '/files',
  '/settings',
  '/study-plans',
  '/recommendations',
  '/persona',
]

/** 旧地址里仍然走重定向的 5 条（study-plans / persona 保留真实页面，见 PR 说明） */
const LEGACY_REDIRECTS = ['/chat', '/search', '/files', '/settings', '/recommendations']

/** 从 redirect 配置里取出目标路径（字符串 / 对象 / 函数三种写法都支持） */
function redirectTargetOf(record: RouteRecordRaw): string | null {
  const redirect = (record as RouteRecordRaw & { redirect?: unknown }).redirect
  if (typeof redirect === 'string') {
    return redirect
  }
  if (typeof redirect === 'function') {
    const result = (redirect as (to: unknown) => unknown)({
      path: '/legacy',
      fullPath: '/legacy',
      query: {},
      hash: '',
      params: {},
      name: undefined,
      matched: [],
      meta: {},
      redirectedFrom: undefined,
    })
    if (typeof result === 'string') {
      return result
    }
    if (result && typeof result === 'object' && 'path' in result) {
      return (result as { path?: string }).path ?? null
    }
    return null
  }
  if (redirect && typeof redirect === 'object' && 'path' in redirect) {
    return (redirect as { path?: string }).path ?? null
  }
  return null
}

describe('路由壳：主线路径', () => {
  it('学生主线路径全部能解析到对应路由，不落 NotFound', () => {
    for (const [path, name] of SHELL_ROUTES) {
      const resolved = router.resolve(path)
      expect(resolved.name, `${path} 未命中 ${name}`).toBe(name)
      expect(resolved.name, `${path} 落到了 NotFound`).not.toBe('NotFound')
    }
  })

  it('三条 deepLink 带参落点能正确取到参数', () => {
    expect(router.resolve('/practice/question/1024').params.questionId).toBe('1024')
    expect(router.resolve('/practice/interview/88').params.sessionId).toBe('88')
    expect(router.resolve('/report/schools/302').params.schoolMajorId).toBe('302')
  })

  it('每条主线路径都带页面标题，占位页才有东西可显示', () => {
    for (const [path] of SHELL_ROUTES) {
      const title = router.resolve(path).meta.title
      expect(typeof title, `${path} 缺少 meta.title`).toBe('string')
    }
  })
})

describe('路由壳：旧地址兼容', () => {
  it('7 条旧地址都能解析，且不落 NotFound', () => {
    for (const path of LEGACY_PATHS) {
      expect(childPaths.has(path.slice(1)), `${path} 没有对应路由`).toBe(true)
      expect(router.resolve(path).name, `${path} 落到了 NotFound`).not.toBe('NotFound')
    }
  })

  it('走重定向的旧地址，目标路径必须在路由表里真实存在', () => {
    for (const path of LEGACY_REDIRECTS) {
      const record = children.find((child) => child.path === path.slice(1))
      expect(record, `${path} 没有对应路由`).toBeTruthy()
      const target = redirectTargetOf(record!)
      expect(target, `${path} 缺少 redirect 配置`).toBeTruthy()
      const normalized = target!.split('?')[0]
      expect(router.resolve(normalized).name, `${path} 重定向到不存在的 ${target}`)
        .not.toBe('NotFound')
    }
  })

  it('study-plans 与 persona 保留真实页面，不吃掉原有 query', () => {
    // 桌宠「去打卡」靠 /persona?checkin=1，删除页面会直接丢掉这个入口
    for (const path of ['study-plans', 'persona']) {
      const record = children.find((child) => child.path === path)
      expect(record, `${path} 没有对应路由`).toBeTruthy()
      expect(redirectTargetOf(record!), `${path} 不应再重定向到别的页面`).toBeNull()
      expect(
        (record as RouteRecordRaw & { component?: unknown }).component,
        `${path} 必须挂真实组件`,
      ).toBeTruthy()
    }
  })

  it('题库管理与原始文件表不再作为学生页面，旧入口重定向到刷题和资料', () => {
    const bank = children.find((child) => child.path === 'learn/bank')
    const files = children.find((child) => child.path === 'learn/files')
    expect(redirectTargetOf(bank!)).toBe('/practice')
    expect(redirectTargetOf(files!)).toBe('/learn/docs')
  })
})

describe('路由壳：deepLink 六类落点', () => {
  const links: Array<[link: DeepLink, expectedName: string]> = [
    [{ type: 'KNOWLEDGE_POINT', id: 1024, path: '/learn/qa?kp=1024' }, 'LearnQA'],
    [{ type: 'QUESTION', id: 1024, path: '/practice/question/1024' }, 'PracticeQuestion'],
    [{ type: 'DOCUMENT', id: 30, path: '/learn/docs?doc=30' }, 'LearnDocs'],
    [{ type: 'TASK', id: 5, path: '/today?task=5' }, 'Today'],
    [{ type: 'SCHOOL', id: 302, path: '/report/schools/302' }, 'ReportSchoolDetail'],
    [{ type: 'INTERVIEW', id: 88, path: '/practice/interview/88' }, 'PracticeInterviewSession'],
  ]

  it('六种类型校验通过后的路径都能落到真实路由', () => {
    for (const [link, expectedName] of links) {
      const target = resolveDeepLink(link)
      expect(target).toBe(link.path)
      expect(router.resolve(target).name, `${link.type} 落点 ${target} 不存在`).toBe(expectedName)
    }
  })

  it('校验失败的兜底路径 /today 也必须真实存在', () => {
    expect(router.resolve(DEEPLINK_FALLBACK).name).toBe('Today')
  })
})
