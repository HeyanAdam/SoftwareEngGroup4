/**
 * 今日页接口适配层。
 * 只调用 GET /api/v1/today/overview（V1.1 §3 / V1.0 §5），不写任何 Mock/fixture。
 * 统一走 shared/api/request.ts，公共请求层已解包 data，业务代码不再读 .data.data。
 */
import { get } from '../../../shared/api/request'
import type { TodayOverview } from '../types'

/** 今日页聚合接口路径（相对 API_BASE_URL=/api/v1） */
export const TODAY_PATHS = {
  overview: '/today/overview',
} as const

/**
 * GET /today/overview：只做组合的聚合接口。
 * 子查询失败由后端塞进 degraded 数组并保持 200；只有 user 拿不到才 401/500。
 */
export function fetchTodayOverview(): Promise<TodayOverview> {
  return get<TodayOverview>(TODAY_PATHS.overview)
}
