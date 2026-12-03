/** 搜索结果类型：知识库、题目、学习计划 */
export type SearchHitType = 'kb' | 'question' | 'plan'

export interface SearchHit {
  id: string
  title: string
  summary: string
  source: string
  type: SearchHitType
  updatedAt: string
}

export interface SearchFilterOption {
  value: SearchHitType | 'all'
  label: string
}
