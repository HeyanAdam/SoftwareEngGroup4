export interface PracticeKnowledgePoint {
  id: number
  name: string
}

export interface PracticeBank {
  subject: string
  label: string
  total: number
  answered: number
  nextQuestionId: number | null
  completed: boolean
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
