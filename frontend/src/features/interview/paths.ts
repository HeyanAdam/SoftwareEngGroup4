/**
 * 复试训练路由路径常量
 *
 * 与 shared/deeplink.ts 的 INTERVIEW 规则一致：/practice/interview/{sessionId}。
 * 路由壳由甲在 app/router 挂载（本 feature 不改路由文件），页面跳转只用这里的常量，
 * 避免各处手写字符串与 deepLink 白名单对不上。
 */

/** 首页（题目列表 + 历史会话），permission: interview:view */
export const INTERVIEW_HOME_PATH = '/practice/interview'

/** 会话 / 报告页路径（深链目标），permission: interview:view */
export function interviewSessionPath(sessionId: number | string): string {
  return `${INTERVIEW_HOME_PATH}/${sessionId}`
}
