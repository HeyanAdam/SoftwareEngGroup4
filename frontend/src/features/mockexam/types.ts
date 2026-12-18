export interface MockPaperQuestion {
  seq: number
  questionId: number
  type: string
  difficulty: string
  stem: string
  options: Record<string, string>
  score: number
  userAnswer?: string | null
  correct?: boolean | null
  correctAnswer?: string | null
  explanation?: string | null
  knowledgePointId: number | null
  knowledgePointName: string
}

export interface MockPaperDetail {
  paperId: number
  title: string
  subject: string
  status: 'CREATED' | 'SCORED' | string
  questionCount: number
  totalScore: number
  score: number | null
  submittedAt: string | null
  questions: MockPaperQuestion[]
}

export interface MockPaperSummary {
  paperId: number
  title: string
  subject: string
  status: string
  questionCount: number
  score: number | null
  totalScore: number
  submittedAt: string | null
}

export interface MockPaperPage {
  items: MockPaperSummary[]
  total: number
}

export interface MockPaperReport {
  paperId: number
  title: string
  score: number
  totalScore: number
  correctCount: number
  questionCount: number
  details: Array<{
    questionId: number
    seq: number
    stem: string
    userAnswer: string | null
    correct: boolean
    correctAnswer: string
    explanation: string
    knowledgePointId: number | null
    knowledgePointName: string
  }>
  weakPoints: Array<{
    knowledgePointId: number
    name: string
    wrongCount: number
  }>
}
