import { apiRequest } from './client'
import type { WeakPoint } from './types'

export interface InterviewReport {
  interviewId: number
  overallScore: number
  overallLevel?: string
  dimensionScore?: Record<string, number>
  strengths?: string[]
  weaknesses?: string[]
  report?: {
    summary?: string
    detailed_review?: Array<{ question_content?: string; comment?: string; score?: number }>
  }
  reviewPlan?: {
    weak_areas?: Array<{ topic: string; score: number; priority: string }>
    study_plan?: Array<{ topic: string; objective: string; actions?: string[]; time_estimate?: string }>
    resources?: Array<{ title: string; type: string; url?: string; desc?: string }>
  }
  createdAt: string
}

export async function getWeakPoints() {
  return apiRequest<WeakPoint[]>('/users/me/weak-points')
}

export async function getInterviewReport(interviewId: number) {
  return apiRequest<InterviewReport>(`/interviews/${interviewId}/report`)
}

export async function deleteInterview(interviewId: number) {
  return apiRequest<boolean>(`/interviews/${interviewId}`, { method: 'DELETE' })
}
