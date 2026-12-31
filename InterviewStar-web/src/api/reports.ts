import { apiRequest } from './client'
import type { InterviewReport, WeakPoint } from './types'

export async function getWeakPoints(): Promise<WeakPoint[]> {
  return apiRequest<WeakPoint[]>('/users/me/weak-points')
}

export async function getInterviewReport(interviewId: number): Promise<InterviewReport> {
  return apiRequest<InterviewReport>(`/interviews/${interviewId}/report`)
}

export async function updateReportReviewProgress(
  interviewId: number,
  completedTopics: string[],
): Promise<string[]> {
  return apiRequest<string[]>(`/interviews/${interviewId}/report/review-progress`, {
    method: 'PUT',
    body: JSON.stringify({ completedTopics }),
  })
}

export async function deleteInterview(interviewId: number): Promise<boolean> {
  return apiRequest<boolean>(`/interviews/${interviewId}`, { method: 'DELETE' })
}
