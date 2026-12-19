/**
 * 文件接口错误类型
 *
 * 上传引擎依赖 httpStatus（401/403 停止任务）、retriable（分片是否重试）和 code，
 * shared/api/request.ts 抛出的 ApiError 没有 retriable，这里集中做一次归一化，
 * 引擎和页面都不需要感知底层 HTTP 客户端。
 */

import { ApiError } from '../../shared/api/request'

/** 可自动重试的 HTTP 状态（网关/服务暂时不可用） */
const RETRIABLE_HTTP_STATUS = new Set([502, 503, 504])

/** 统一错误对象：业务码 + HTTP 状态 + 是否可重试 */
export class FileApiError extends Error {
  code: number
  httpStatus: number
  /** 网络异常 / 超时 / 502 503 504 时可重试，其余直接失败 */
  retriable: boolean

  constructor(options: {
    message: string
    code?: number
    httpStatus?: number
    retriable?: boolean
  }) {
    super(options.message)
    this.name = 'FileApiError'
    this.code = options.code ?? -1
    this.httpStatus = options.httpStatus ?? 0
    this.retriable = options.retriable ?? false
  }
}

/** 把统一请求层的 ApiError 归一化为 FileApiError */
export function toFileApiError(error: unknown): FileApiError {
  if (error instanceof FileApiError) return error
  if (error instanceof ApiError) {
    const httpStatus = error.httpStatus
    return new FileApiError({
      message: error.message || '请求失败',
      code: error.code,
      httpStatus,
      retriable: httpStatus === 0 || RETRIABLE_HTTP_STATUS.has(httpStatus),
    })
  }
  return new FileApiError({
    message: error instanceof Error && error.message ? error.message : '请求失败',
  })
}
