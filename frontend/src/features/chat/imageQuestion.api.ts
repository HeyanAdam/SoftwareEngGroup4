/**
 * 拍照搜题接口层（契约：/api/v1/question-images、/api/v1/image-question-tasks）
 *
 * 只做「请求 → 类型化数据」，不写页面逻辑；压缩与轮询在 imageQuestion.task.ts。
 */

import { get, post, upload } from '../../shared/api/request'
import { createIdempotencyKey } from '../../shared/api/request'

export const IMAGE_QUESTION_PATHS = {
  upload: '/question-images',
  tasks: '/image-question-tasks',
  task: (taskId: number): string => `/image-question-tasks/${taskId}`,
  retry: (taskId: number): string => `/image-question-tasks/${taskId}/retry`,
  cancel: (taskId: number): string => `/image-question-tasks/${taskId}/cancel`,
  /** 预览地址过期后用它换新的（后端 60 分钟有效） */
  fileContent: (fileId: number): string => `/files/${fileId}/content`,
} as const

export type RecognitionSubject = 'MATH' | 'ENGLISH' | 'POLITICS' | 'MAJOR' | string

export interface RecognitionOption {
  key: string
  text: string
}

/** 视觉识别结果（与后端 QuestionVisionClient.Recognition 一一对应） */
export interface QuestionRecognition {
  subject: RecognitionSubject
  questionText: string
  formulas: string[]
  options: RecognitionOption[]
  knowledgePoints: string[]
  confidence: number
}

export type ImageTaskStatus = 'QUEUED' | 'PROCESSING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED'

export interface QuestionImageUploadResult {
  fileId: number
  previewUrl: string
  expiresInMinutes: number
  width: number
  height: number
  contentType: string
  fileSize: number
}

export interface ImageQuestionTaskView {
  taskId: number
  status: ImageTaskStatus
  progress: number
  retryCount: number
  errorMessage: string | null
  retryable: boolean
  fileId: number | null
  extraQuestion: string | null
  recognition: QuestionRecognition | null
}

export interface CreatedImageTask {
  taskId: number
  status: ImageTaskStatus
}

/** 上传题目图片（file 字段名与后端 @RequestParam("file") 一致） */
export async function uploadQuestionImage(
  file: Blob,
  filename: string,
  onProgress?: (percent: number) => void,
): Promise<QuestionImageUploadResult> {
  const form = new FormData()
  form.append('file', file, filename)
  return upload<QuestionImageUploadResult>(IMAGE_QUESTION_PATHS.upload, form, {
    onUploadProgress: (event) => {
      if (!onProgress || !event.total) return
      onProgress(Math.min(100, Math.round((event.loaded / event.total) * 100)))
    },
  })
}

/** 创建识别任务；同一张图重复点击必须带同一个幂等键 */
export function createImageQuestionTask(
  fileId: number,
  extraQuestion?: string,
  idempotencyKey?: string,
): Promise<CreatedImageTask> {
  return post<CreatedImageTask>(
    IMAGE_QUESTION_PATHS.tasks,
    { fileId, extraQuestion: extraQuestion?.trim() || null },
    { headers: { 'Idempotency-Key': idempotencyKey ?? createIdempotencyKey() } },
  )
}

export function fetchImageQuestionTask(taskId: number): Promise<ImageQuestionTaskView> {
  return get<ImageQuestionTaskView>(IMAGE_QUESTION_PATHS.task(taskId))
}

export function retryImageQuestionTask(taskId: number): Promise<CreatedImageTask> {
  return post<CreatedImageTask>(IMAGE_QUESTION_PATHS.retry(taskId))
}

export function cancelImageQuestionTask(taskId: number): Promise<void> {
  return post<void>(IMAGE_QUESTION_PATHS.cancel(taskId))
}

/** 刷新过期预览地址 */
export async function refreshPreviewUrl(fileId: number): Promise<string> {
  const data = await get<{ url: string; expiresInMinutes: number }>(
    IMAGE_QUESTION_PATHS.fileContent(fileId),
  )
  return data.url
}
