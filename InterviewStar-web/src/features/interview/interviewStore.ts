import { create } from 'zustand'

export interface ScoreEvent {
  score: number
  feedback?: string
  hit: string[]
  missed: string[]
}

interface InterviewState {
  connected: boolean
  stage: string
  stageMessage: string
  questionNum: number
  questionTotal: number
  progressCurrent: number
  progressTotal: number
  question: string
  scores: ScoreEvent[]
  report: string
  reviewPlan: string
  reportReady: boolean
  reviewReady: boolean
  error: string
  degraded: boolean
  complete: boolean
  interrupted: boolean
  reset: () => void
  setConnected: (connected: boolean) => void
  receive: (message: Record<string, unknown>) => void
}

const initial = {
  connected: false,
  stage: '',
  stageMessage: '',
  questionNum: 0,
  questionTotal: 0,
  progressCurrent: 0,
  progressTotal: 0,
  question: '',
  scores: [] as ScoreEvent[],
  report: '',
  reviewPlan: '',
  reportReady: false,
  reviewReady: false,
  error: '',
  degraded: false,
  complete: false,
  interrupted: false,
}

export const useInterviewStore = create<InterviewState>((set) => ({
  ...initial,
  reset: () => set(initial),
  setConnected: (connected) => set({ connected }),
  receive: (message) => set((state) => {
    const type = String(message.type)
    if (type === 'stage_change') {
      const stage = String(message.stage || '')
      return {
        stage,
        stageMessage: String(message.message || ''),
        degraded: stage === 'rag_degraded' || state.degraded,
        interrupted: stage === 'interrupted' || state.interrupted,
        progressCurrent: typeof message.current === 'number' ? message.current : state.progressCurrent,
        progressTotal: typeof message.total === 'number' ? message.total : state.progressTotal,
      }
    }
    if (type === 'question') {
      return {
        question: String(message.content || ''),
        questionNum: Number(message.question_num || 0),
        questionTotal: Number(message.total || state.questionTotal),
      }
    }
    if (type === 'score') {
      return {
        scores: [...state.scores, {
          score: Number(message.score),
          feedback: String(message.feedback || ''),
          hit: (message.key_points_hit as string[] | undefined) || [],
          missed: (message.key_points_missed as string[] | undefined) || [],
        }],
      }
    }
    if (type === 'report') return { report: String(message.content || ''), reportReady: true }
    if (type === 'review_plan') return { reviewPlan: String(message.content || ''), reviewReady: true }
    if (type === 'error') return { error: String(message.message || '面试处理失败') }
    if (type === 'interview_complete') return { complete: true }
    return state
  }),
}))
