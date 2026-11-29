/**
 * 题库规则（成员 C 文档 §12.1）：只有 APPROVED + PUBLISHED 才能参与推荐；
 * 选择题必须有选项，答案必须落在选项键内。
 */
import type { Question, QuestionType } from '../types'

/** 需要选项的题型 */
const OPTION_REQUIRED_TYPES: QuestionType[] = ['SINGLE_CHOICE', 'MULTIPLE_CHOICE']

export function requiresOptions(type: QuestionType): boolean {
  return OPTION_REQUIRED_TYPES.includes(type)
}

/** 是否可用于推荐：契约 §9.7「题目只有 APPROVED + PUBLISHED 才能参与推荐」 */
export function canRecommend(question: Pick<Question, 'reviewStatus' | 'publishStatus'>): boolean {
  return question.reviewStatus === 'APPROVED' && question.publishStatus === 'PUBLISHED'
}

export interface QuestionDraft {
  questionCode: string
  stem: string
  type: QuestionType
  answer: string
  options: Record<string, string> | null
  knowledgePoints: Array<{ id: number }>
}

/** 新增/编辑弹窗的提交前校验，返回第一条可读错误，通过时返回 null */
export function validateQuestionDraft(draft: QuestionDraft): string | null {
  const answer = (draft.answer ?? '').trim()
  if (!draft.questionCode.trim()) return '题目编号必填'
  if (!draft.stem.trim()) return '题干必填'

  if (requiresOptions(draft.type)) {
    const keys = Object.keys(draft.options ?? {})
    if (keys.length < 2) return '选择题至少需要两个选项'
    const filled = keys.filter((key) => (draft.options?.[key] ?? '').trim())
    if (filled.length !== keys.length) return '选项内容不能为空'
    if (!answer) return '答案必填'
    const answerKeys = answer
      .split(/[，,、\s]+/)
      .map((item) => item.trim())
      .filter(Boolean)
    if (!answerKeys.length) return '答案必填'
    const illegal = answerKeys.find((key) => !keys.includes(key))
    if (illegal) return `答案“${illegal}”不在选项范围内`
  } else if (!answer) {
    return '答案必填'
  }

  if (!draft.knowledgePoints.length) return '请至少绑定一个主知识点'
  return null
}

/** 题干摘要：表格列里只显示一行 */
export function summarizeStem(stem: string, maxLength = 40): string {
  const normalized = stem.replace(/\s+/g, ' ').trim()
  return normalized.length > maxLength ? `${normalized.slice(0, maxLength)}…` : normalized
}
