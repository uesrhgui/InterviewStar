import { apiRequest, queryString } from './client'
import { useAuthStore } from '../auth/authStore'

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

export interface InterviewHistoryItem {
  id: number
  position?: string
  status: string
  overallScore?: number
  overallLevel?: string
  questionCount?: number
  errorCode?: string
  createdAt: string
  finishedAt?: string
}

export interface InterviewHistoryParams {
  position?: string
  status?: string
  startDate?: string
  endDate?: string
  page?: number
  size?: number
}

export async function listInterviewHistory(params: InterviewHistoryParams) {
  return apiRequest<{ records: InterviewHistoryItem[]; total: number; current: number; size: number }>(
    `/interviews${queryString({ ...params })}`,
  )
}

export async function exportInterviewMarkdown(interviewId: number) {
  const token = useAuthStore.getState().token
  const response = await fetch(`/api/v1/interviews/${interviewId}/export`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
  if (!response.ok) throw new Error(`导出失败（${response.status}）`)
  return response.blob()
}
