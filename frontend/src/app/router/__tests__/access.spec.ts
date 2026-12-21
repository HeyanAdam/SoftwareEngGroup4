import { describe, expect, it } from 'vitest'
import {
  decideAccess,
  hasAdminScope,
  QA_PERMISSION,
  resolveLandingPath,
  STUDY_PLAN_PERMISSIONS,
  TODAY_PERMISSION,
} from '../access'

/**
 * 成员甲 §4.3：根路径落地页选择规则
 * 1. 有 today:view → /today；
 * 2. 无今日权限但有答疑权限 → /learn/qa；
 * 3. 都没有 → /403。
 */
describe('resolveLandingPath', () => {
  it('有 today:view → 进入今日页', () => {
    expect(resolveLandingPath(['today:view'])).toBe('/today')
  })

  it('同时有今日和答疑权限时，今日优先', () => {
    expect(resolveLandingPath(['chat:send', 'today:view'])).toBe('/today')
  })

  it('无今日权限但有答疑权限 → 进入答疑页', () => {
    expect(resolveLandingPath(['chat:send'])).toBe('/learn/qa')
  })

  it('两样都没有 → 进入 403', () => {
    expect(resolveLandingPath([])).toBe('/403')
  })

  it('旧的学习计划/文件权限不再决定落地页，仍回 403', () => {
    expect(resolveLandingPath(['study-plan:view', 'file:view'])).toBe('/403')
  })

  it('权限码常量与契约一致', () => {
    expect(TODAY_PERMISSION).toBe('today:view')
    expect(QA_PERMISSION).toBe('chat:send')
    expect([...STUDY_PLAN_PERMISSIONS]).toEqual(['study-plan:view', 'study-plan:create'])
  })
})

/**
 * 后台准入：不再只看 admin: 前缀。
 * 给学生角色补一条 kb:view，后端 admin_access=true，该学生也能进后台（只看到知识库页）。
 */
describe('后台准入', () => {
  it('只有学生侧权限 → 不能进后台', () => {
    expect(hasAdminScope(['chat:send', 'file:view'])).toBe(false)
    expect(
      decideAccess({ scope: 'admin', token: 't', loaded: true, permissions: ['chat:send'] }),
    ).toEqual({ type: 'forbidden', reason: 'scope' })
  })

  it('持有 admin:* 权限 → 可进后台', () => {
    expect(hasAdminScope(['admin:role:list'])).toBe(true)
  })

  it('只有 kb:view 但后端给出 admin_access → 可进后台，且按菜单权限放行知识库页', () => {
    expect(hasAdminScope(['kb:view'], true)).toBe(true)
    expect(
      decideAccess({
        scope: 'admin',
        token: 't',
        loaded: true,
        permissions: ['kb:view'],
        adminAccess: true,
        requiredPermission: 'kb:view',
      }),
    ).toEqual({ type: 'allow' })
  })

  it('有后台准入但没有该页权限 → 仍 403', () => {
    expect(
      decideAccess({
        scope: 'admin',
        token: 't',
        loaded: true,
        permissions: ['kb:view'],
        adminAccess: true,
        requiredPermission: 'admin:user:list',
      }),
    ).toEqual({ type: 'forbidden', reason: 'permission' })
  })
})
