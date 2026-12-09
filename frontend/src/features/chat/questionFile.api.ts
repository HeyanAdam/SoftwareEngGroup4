/**
 * 题目文档解析接口层（契约：POST /api/v1/question-files）
 *
 * 与拍照搜题互补：图片走 OCR，文档直接抽文字。
 * 解析结果只用来填充输入框，不产生异步任务。
 */

import { upload } from '../../shared/api/request'

export const QUESTION_FILE_PATHS = {
  parse: '/question-files',
} as const

/** 允许的扩展名，与后端 QuestionFileTextExtractor.ALLOWED 保持一致 */
export const DOC_ACCEPT = '.txt,.md,.docx,.pdf'
export const DOC_MAX_BYTES = 10 * 1024 * 1024

export interface QuestionFileParseResult {
  fileName: string
  fileType: string
  text: string
  charCount: number
  truncated: boolean
}

export function parseQuestionFile(file: File): Promise<QuestionFileParseResult> {
  const form = new FormData()
  form.append('file', file, file.name)
  return upload<QuestionFileParseResult>(QUESTION_FILE_PATHS.parse, form)
}

/** 前端先做一次类型与大小校验，避免白跑一次请求 */
export function checkDocFile(file: File): string | null {
  const name = file.name.toLowerCase()
  const ok = ['.txt', '.md', '.docx', '.pdf'].some((ext) => name.endsWith(ext))
  if (!ok) {
    return '只支持 txt / md / docx / pdf，老版 .doc 请另存为 .docx'
  }
  if (file.size > DOC_MAX_BYTES) {
    return '文档最大 10MB，请压缩后再上传'
  }
  return null
}