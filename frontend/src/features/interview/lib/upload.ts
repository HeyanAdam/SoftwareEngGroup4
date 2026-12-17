/**
 * 录制视频上传路径选择（复用 features/file 现有能力，禁止手写 XHR 分片）
 *
 * - Blob ≤ SMALL_FILE_MAX_SIZE（50MB，与后端 MAX_DIRECT_SIZE 一致）→ file.api.ts 小文件直传 uploadSmall；
 *   复试作答录制一般 1~3 分钟 webm（vp9/opus），远小于 50MB，直传是主路径；
 * - 超过阈值 → UploadEngine 分片上传引擎（SHA-256 秒传 / 断点续传由引擎负责），
 *   通过 onCompleted 拿 FileObject。
 *
 * 拿到 FileObject 后取其 `id`（注意：字段名是 id，不是 fileId）提交给
 * POST /interview/sessions/{id}/media。
 */

import { uploadSmall } from '../../file/file.api'
import type { FileObject, FileScene } from '../../file/types'
import { SMALL_FILE_MAX_SIZE, UploadEngine } from '../../file/uploader'

/**
 * 复试录制上传场景值 'interview'：后端 FileService.SCENES 与 ALLOWED_EXTENSIONS 已加该值及 webm/mp4/wav/m4a/mov 白名单。
 * file/types.ts 的 FileScene 是文件模块维护的五个大写场景，这里不扩它，用断言传入；
 * 是否统一成大写 'INTERVIEW' 由文件模块 owner 决定（契约文档未约定 scene 取值）。
 */
export const INTERVIEW_UPLOAD_SCENE = 'interview' as unknown as FileScene

/** 录制 Blob → 上传用 File（文件名带会话 id 与时间戳，扩展名按实际 mime 判定） */
export function buildRecordingFile(blob: Blob, sessionId: number): File {
  const ext = blob.type.includes('mp4') ? 'mp4' : 'webm'
  return new File([blob], `interview-${sessionId}-${Date.now()}.${ext}`, {
    type: blob.type || 'video/webm',
  })
}

/**
 * 上传录制视频，返回 FileObject（用 .id 作为 media 接口的 fileId）。
 * onProgress 收 0-100 的百分比，两条路径统一暴露给页面进度条。
 */
export async function uploadRecording(
  blob: Blob,
  sessionId: number,
  onProgress?: (percent: number) => void,
): Promise<FileObject> {
  const file = buildRecordingFile(blob, sessionId)
  if (file.size <= SMALL_FILE_MAX_SIZE) {
    return uploadSmall(file, INTERVIEW_UPLOAD_SCENE, onProgress)
  }
  return uploadViaEngine(file, onProgress)
}

/** 大文件走 UploadEngine：addFiles + start，onCompleted / onFailed 收敛成 Promise */
function uploadViaEngine(file: File, onProgress?: (percent: number) => void): Promise<FileObject> {
  return new Promise<FileObject>((resolve, reject) => {
    let settled = false
    const engine = new UploadEngine({
      onCompleted: (_task, uploaded) => {
        if (settled) return
        settled = true
        resolve(uploaded)
      },
      onFailed: (_task, error) => {
        if (settled) return
        settled = true
        reject(error)
      },
      onProgress: (task) => {
        onProgress?.(task.progress)
      },
    })
    engine.addFiles([file], INTERVIEW_UPLOAD_SCENE)
    engine.start()
  })
}
