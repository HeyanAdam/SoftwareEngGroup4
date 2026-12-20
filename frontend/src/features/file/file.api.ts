/**
 * 文件接口封装
 *
 * 【精读】所属任务：文件分片与断点续传（前端接口层）。
 * 【精读】文件定位：前端访问 /api/v1/files 上传链路的唯一出口，覆盖直传、批量、会话、分片、合并、取消；UploadEngine 通过 FileApiPort 接口调用它，单测可注入假实现。
 * 【精读】统一约定：全部经 mapError 抛 FileApiError（保留 httpStatus/retriable）；分片与小文件上传请求单独传 timeout: 120000，因为统一请求层默认 15 秒不够传大文件。
 * 【精读】三个易忽略的协议点：initUploadSession 必须带 Idempotency-Key；uploadPart 的分片字段名是 part、哈希放请求头 X-Part-Hash；complete 的 scene 通过 query 传（不是 body）。
 * 【精读】答辩提醒：前端不做本地过滤/切片校验，参数原样交给后端；列表/详情/下载/删除接口不在当前上传链路中。
 *
 * 后端实现：`modules/file/controller/FileController.java`（前缀 /api/v1/files）
 * 请求统一走 `shared/api/request.ts`（自带 Token、X-Request-Id、401/403 处理），
 * 抛出的 ApiError 在这里统一归一化为 FileApiError，供上传引擎判断重试/停止。
 */

import { del, get, post, put } from '../../shared/api/request'
import { toFileApiError } from './file.error'
import type {
  FileObject,
  FileScene,
  InitUploadSessionRequest,
  UploadSession,
} from './types'

const FILES = '/files'

/** 请求失败统一转成 FileApiError（保留 retriable / httpStatus） */
function mapError<T>(promise: Promise<T>): Promise<T> {
  return promise.catch((error: unknown) => {
    throw toFileApiError(error)
  })
}

/** 小文件直传 POST /files（`file` + `scene`），同用户同 SHA-256 后端秒传 */
export function uploadSmall(
  file: File,
  scene: FileScene,
  onProgress?: (percent: number) => void,
  signal?: AbortSignal,
): Promise<FileObject> {
  const form = new FormData()
  form.append('file', file, file.name)
  return mapError(
    post<FileObject>(FILES, form, {
      params: { scene },
      timeout: 120000,
      signal,
      onUploadProgress: (event) => {
        if (!onProgress || !event.total) return
        onProgress(Math.min(100, Math.round((event.loaded / event.total) * 100)))
      },
    }),
  )
}

/** 批量直传 POST /files/upload（`files[]` + `scene`） */
export function uploadBatch(
  files: File[],
  scene: FileScene,
  onProgress?: (percent: number) => void,
): Promise<FileObject[]> {
  const form = new FormData()
  for (const file of files) {
    form.append('files', file, file.name)
  }
  return mapError(
    post<FileObject[]>(`${FILES}/upload`, form, {
      params: { scene },
      timeout: 120000,
      onUploadProgress: (event) => {
        if (!onProgress || !event.total) return
        onProgress(Math.min(100, Math.round((event.loaded / event.total) * 100)))
      },
    }),
  )
}

/** 初始化分片会话 POST /files/upload-sessions（Idempotency-Key 必填） */
export function initUploadSession(
  payload: InitUploadSessionRequest,
  idempotencyKey: string,
): Promise<UploadSession> {
  return mapError(
    post<UploadSession>(`${FILES}/upload-sessions`, payload, {
      headers: { 'Idempotency-Key': idempotencyKey },
    }),
  )
}

/** 查询会话进度 GET /files/upload-sessions/{sessionId} */
export function getUploadSession(sessionId: number): Promise<UploadSession> {
  return mapError(get<UploadSession>(`${FILES}/upload-sessions/${sessionId}`))
}

/** 上传单个分片 PUT /files/upload-sessions/{sessionId}/parts/{partNumber} */
export function uploadPart(
  sessionId: number,
  partNumber: number,
  blob: Blob,
  hash: string,
): Promise<UploadSession> {
  const form = new FormData()
  form.append('part', blob, `${partNumber}.part`)
  return mapError(
    put<UploadSession>(`${FILES}/upload-sessions/${sessionId}/parts/${partNumber}`, form, {
      headers: { 'X-Part-Hash': hash },
      timeout: 120000,
    }),
  )
}

/** 合并分片 POST /files/upload-sessions/{sessionId}/complete?scene=... */
export function completeUploadSession(sessionId: number, scene: FileScene): Promise<FileObject> {
  return mapError(
    post<FileObject>(`${FILES}/upload-sessions/${sessionId}/complete`, undefined, {
      params: { scene },
      timeout: 120000,
    }),
  )
}

/** 取消会话 DELETE /files/upload-sessions/{sessionId} */
export function cancelUploadSession(sessionId: number): Promise<void> {
  return mapError(del<void>(`${FILES}/upload-sessions/${sessionId}`))
}
