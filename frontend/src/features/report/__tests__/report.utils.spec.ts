import { describe, expect, it } from 'vitest'
import type { PaperListItem } from '../../mockexam/types'
import {
  interviewStatusLabel,
  mockPaperScoreLabel,
  mockPaperStatusLabel,
  recentMockPapers,
  shortDateTime,
} from '../utils'

function paper(overrides: Partial<PaperListItem>): PaperListItem {
  return {
    paperId: 1,
    title: '数学模拟卷一',
    subject: '数学',
    questionCount: 10,
    totalScore: 100,
    status: 'SCORED',
    score: 80,
    correctCount: 8,
    startedAt: null,
    submittedAt: '2026-12-18T10:00:00+08:00',
    createTime: '2026-12-18T09:00:00+08:00',
    ...overrides,
  }
}

describe('recentMockPapers（最近模考只展示已提交/已判分）', () => {
  it('过滤草稿与答题中，保持接口顺序并截断到 limit', () => {
    const list = [
      paper({ paperId: 1, status: 'SCORED' }),
      paper({ paperId: 2, status: 'CREATED' }),
      paper({ paperId: 3, status: 'SUBMITTED' }),
      paper({ paperId: 4, status: 'ANSWERING' }),
      paper({ paperId: 5, status: 'SCORED' }),
    ]
    expect(recentMockPapers(list, 3).map((p) => p.paperId)).toEqual([1, 3, 5])
  })

  it('不超过 limit 条', () => {
    const list = [paper({ paperId: 1 }), paper({ paperId: 2 })]
    expect(recentMockPapers(list, 3)).toHaveLength(2)
  })
})

describe('展示辅助文案', () => {
  it('模考状态与分数', () => {
    expect(mockPaperStatusLabel('SUBMITTED')).toBe('已提交')
    expect(mockPaperStatusLabel('SCORED')).toBe('已判分')
    expect(mockPaperScoreLabel(paper({ score: 86.5 }))).toBe('86.5 分')
    expect(mockPaperScoreLabel(paper({ score: null }))).toBe('未出分')
  })

  it('复试状态复用戊模块的状态文案', () => {
    expect(interviewStatusLabel('FINISHED')).toBe('已完成')
    expect(interviewStatusLabel('CREATED')).toBe('待录制')
  })

  it('时间只截到分钟，空值显示 —', () => {
    expect(shortDateTime('2026-12-18T09:30:00+08:00')).toBe('2026-12-18 09:30')
    expect(shortDateTime(null)).toBe('—')
    expect(shortDateTime(undefined)).toBe('—')
  })
})
