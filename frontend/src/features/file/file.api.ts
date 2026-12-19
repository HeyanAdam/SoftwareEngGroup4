/**
 * 文件接口封装
 *
 * 后端实现：`modules/file/controller/FileController.java`（前缀 /api/v1/files）
 * 请求统一走 `shared/api/request.ts`（自带 Token、X-Request-Id、401/403 处理），
 * 抛出的 ApiError 在这里统一归一化为 FileApiError，供上传引擎判断重试/停止。
 */

import { del, get, post, put } from '../../shared/api/request'
import { FileApiError, toFileApiError } from './file.error'
import type {
  FileListQuery,
  FileObject,
  FilePage,
  FileScene,
  InitUploadSessionRequest,
  UploadSession,
} from './types'

export { FileApiError }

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

/** 我的文件分页 GET /files?scene=&page=&size= */
export function listFiles(query: FileListQuery = {}): Promise<FilePage> {
  return mapError(
    get<FilePage>(FILES, {
      params: {
        scene: query.scene,
        page: query.page ?? 1,
        size: query.size ?? 10,
      },
    }),
  )
}

/** 文件详情 GET /files/{fileId} */
export function getFile(fileId: number): Promise<FileObject> {
  return mapError(get<FileObject>(`${FILES}/${fileId}`))
}

/** 删除文件 DELETE /files/{fileId}（后端逻辑删除 + 删 MinIO 对象） */
export function deleteFile(fileId: number): Promise<void> {
  return mapError(del<void>(`${FILES}/${fileId}`))
}

/** 60 分钟有效的预签名下载地址 GET /files/{fileId}/content */
export async function getDownloadUrl(fileId: number): Promise<string> {
  const data = await mapError(
    get<{ url: string; expiresInMinutes: number }>(`${FILES}/${fileId}/content`),
  )
  return data?.url ?? ''
}
