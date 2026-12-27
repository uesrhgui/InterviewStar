import { apiDownloadBlob, apiRequest, queryString } from './client'
import type {
  InterviewCreateInput,
  InterviewHistoryItem,
  InterviewHistoryParams,
  InterviewQuestionSnapshot,
  InterviewSession,
  Page,
} from './types'

export async function createInterview(payload: InterviewCreateInput): Promise<number> {
  return apiRequest<number>('/interviews', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function getInterview(interviewId: number): Promise<InterviewSession> {
  return apiRequest<InterviewSession>(`/interviews/${interviewId}`)
}

export async function getInterviewQuestions(
  interviewId: number,
): Promise<InterviewQuestionSnapshot[]> {
  return apiRequest<InterviewQuestionSnapshot[]>(`/interviews/${interviewId}/questions`)
}

export async function issueInterviewTicket(interviewId: number): Promise<string> {
  return apiRequest<string>(`/interviews/${interviewId}/ws-ticket`, { method: 'POST' })
}

export async function listInterviewHistory(
  params: InterviewHistoryParams,
): Promise<Page<InterviewHistoryItem>> {
  return apiRequest<Page<InterviewHistoryItem>>(`/interviews${queryString({ ...params })}`)
}

export async function exportInterviewMarkdown(interviewId: number): Promise<Blob> {
  return apiDownloadBlob(`/interviews/${interviewId}/export`)
}
