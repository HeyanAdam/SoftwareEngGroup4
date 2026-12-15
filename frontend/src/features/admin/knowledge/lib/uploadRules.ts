/**
 * 上传前校验（成员 C 文档 §9）：文件类型、单文件大小、总大小、必填知识点、名称长度。
 * 校验必须在提交前给出可读原因，不能等后端 400。
 */

/** 与后端解析器对齐的可接受扩展名（md/txt/pdf/docx） */
export const ACCEPTED_EXTENSIONS = ['md', 'txt', 'pdf', 'docx'] as const

export const MAX_FILE_SIZE = 20 * 1024 * 1024
export const MAX_TOTAL_SIZE = 50 * 1024 * 1024
export const MAX_SOURCE_NAME_LENGTH = 255

export interface UploadCandidate {
  name: string
  size: number
}

export interface UploadSelection {
  files: UploadCandidate[]
  knowledgePointIds: number[]
  sourceName: string
  /** 该科目下还没有知识点时传 false：允许先上传，发布前再绑定 */
  requireKnowledgePoints?: boolean
}

export interface UploadValidationResult {
  ok: boolean
  /** 整体不通过的原因（阻止提交） */
  errors: string[]
  /** 单个文件被拒绝的原因，提交时这些文件跳过、其余照常上传 */
  rejected: Array<{ name: string; reason: string }>
  accepted: UploadCandidate[]
}

function extensionOf(name: string): string {
  const index = name.lastIndexOf('.')
  return index >= 0 ? name.slice(index + 1).toLowerCase() : ''
}

/**
 * 校验一次上传选择。
 * - 知识点必填：契约 §14「未绑定知识点的文档不能发布」，这里提前拦住；
 * - 单个文件超限只剔除该文件，不整批失败，避免「一个坏文件拖死整批」。
 */
export function validateUploadSelection(selection: UploadSelection): UploadValidationResult {
  const errors: string[] = []
  const rejected: Array<{ name: string; reason: string }> = []
  const accepted: UploadCandidate[] = []

  if (!selection.files.length) {
    errors.push('请至少选择一个文件')
  }
  if (selection.requireKnowledgePoints !== false && !selection.knowledgePointIds.length) {
    errors.push('请至少绑定一个主要知识点')
  }
  if (!selection.sourceName.trim()) {
    errors.push('请填写来源名称')
  } else if (selection.sourceName.trim().length > MAX_SOURCE_NAME_LENGTH) {
    errors.push(`来源名称不能超过 ${MAX_SOURCE_NAME_LENGTH} 个字符`)
  }

  selection.files.forEach((file) => {
    if (!file.name.trim()) {
      rejected.push({ name: file.name, reason: '文件名称为空' })
      return
    }
    const ext = extensionOf(file.name)
    if (!ACCEPTED_EXTENSIONS.includes(ext as (typeof ACCEPTED_EXTENSIONS)[number])) {
      rejected.push({ name: file.name, reason: `不支持的文件类型 .${ext || '未知'}` })
      return
    }
    if (file.size <= 0) {
      rejected.push({ name: file.name, reason: '文件为空' })
      return
    }
    if (file.size > MAX_FILE_SIZE) {
      rejected.push({ name: file.name, reason: `单文件超过 ${MAX_FILE_SIZE / 1024 / 1024} MB` })
      return
    }
    accepted.push(file)
  })

  const totalSize = accepted.reduce((sum, file) => sum + file.size, 0)
  if (totalSize > MAX_TOTAL_SIZE) {
    errors.push(`本次文件合计超过 ${MAX_TOTAL_SIZE / 1024 / 1024} MB，请分批上传`)
  }

  return {
    ok: errors.length === 0 && accepted.length > 0,
    errors,
    rejected,
    accepted,
  }
}
