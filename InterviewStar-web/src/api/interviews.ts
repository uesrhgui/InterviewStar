import { apiRequest } from './client'

export interface InterviewSession {
  id: number
  status: string
  position?: string
  errorCode?: string
  createdAt: string
  startedAt?: string
  finishedAt?: string
}

export interface InterviewQuestionSnapshot {
  id: number
  questionNo: number
  questionSnapshot: string
  answer?: string
  score?: number
  scoreStatus: string
  feedback?: string
}

export async function createInterview(payload: { jd: string; resume: string; selectedBankIds: number[] }) {
  return apiRequest<number>('/interviews', { method: 'POST', body: JSON.stringify(payload) })
}

export async function getInterview(interviewId: number) {
  return apiRequest<InterviewSession>(`/interviews/${interviewId}`)
}

export async function getInterviewQuestions(interviewId: number) {
  return apiRequest<InterviewQuestionSnapshot[]>(`/interviews/${interviewId}/questions`)
}

export async function issueInterviewTicket(interviewId: number) {
  return apiRequest<string>(`/interviews/${interviewId}/ws-ticket`, { method: 'POST' })
}
