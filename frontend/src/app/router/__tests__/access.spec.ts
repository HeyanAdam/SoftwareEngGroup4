import { describe, expect, it } from 'vitest'
import {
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
