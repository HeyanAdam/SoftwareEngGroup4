/**
 * deepLink 落点对齐：页面用 paths.ts 拼出的会话路径必须能通过 shared/deeplink.ts 唯一出口的校验，
 * 否则今日页 / 报告页的 INTERVIEW 深链会被打回 /today，而路由挂载后才会暴露。
 */
import { describe, expect, it } from 'vitest'
import { DEEPLINK_FALLBACK, resolveDeepLink } from '../../../shared/deeplink'
import { INTERVIEW_HOME_PATH, interviewSessionPath } from '../paths'

describe('interview 路径常量与 deepLink 规则对齐', () => {
  it('会话路径能被 resolveDeepLink 原样放行', () => {
    for (const id of [1, 7, 12345]) {
      const path = interviewSessionPath(id)
      expect(path).toBe(`${INTERVIEW_HOME_PATH}/${id}`)
      expect(resolveDeepLink({ type: 'INTERVIEW', id, path })).toBe(path)
    }
  })

  it('首页路径与 deepLink 前缀一致，ID 不匹配时仍回落今日页', () => {
    expect(INTERVIEW_HOME_PATH).toBe('/practice/interview')
    expect(resolveDeepLink({ type: 'INTERVIEW', id: 7, path: '/practice/interview/8' })).toBe(
      DEEPLINK_FALLBACK,
    )
  })
})
