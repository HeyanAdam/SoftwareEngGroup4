export interface PracticeKnowledgePoint {
  id: number
  name: string
}

export interface PracticeCatalogItem {
  id: number
  stem: string
  subject: string
  type: string
  difficulty: string
  knowledgePoints: PracticeKnowledgePoint[]
}

export interface PracticeCatalogPage {
  items: PracticeCatalogItem[]
  total: number
  subjects: string[]
}

export interface PracticeQuestion {
  id: number
  questionCode: string
  type: string
  difficulty: string
  stem: string
  options: Record<string, string>
  knowledgePoints: PracticeKnowledgePoint[]
}

export interface StartPracticeResult {
  attemptId: number
  questionId: number
  status: string
  startedAt: string
}

export interface SubmitPracticeResult {
  attemptId: number
  correct: boolean
  correctAnswer: string
  explanation: string
  knowledgePointState?: {
    knowledgePointId: number
    masteryScore: number
    weaknessLabel: string
  } | null
}
