import { apiRequest, queryString } from './client'
import type { ImportTask, Page, Question, QuestionBank, QuestionInput } from './types'

export async function listBanks(scope: 'OFFICIAL' | 'MINE', keyword = '', page = 1, size = 20) {
  return apiRequest<Page<QuestionBank>>(`/question-banks${queryString({ scope, keyword, page, size })}`)
}

export async function getBank(id: number) {
  return apiRequest<QuestionBank>(`/questionBank/get/vo${queryString({ id })}`)
}

export async function createBank(
  payload: { title: string; description?: string; memberOnly?: boolean },
  official = false,
) {
  return apiRequest<number>(official ? '/questionBank/add' : '/question-banks', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function updateBank(id: number, payload: Partial<QuestionBank>) {
  return apiRequest<boolean>(`/question-banks/${id}`, { method: 'PATCH', body: JSON.stringify(payload) })
}

export async function deleteBank(id: number) {
  return apiRequest<boolean>(`/question-banks/${id}`, { method: 'DELETE' })
}

export async function listBankQuestions(bankId: number, page = 1, size = 50, keyword = '') {
  return apiRequest<Page<Question>>(`/question-banks/${bankId}/questions${queryString({ page, size, keyword })}`)
}

export async function getQuestion(id: number) {
  return apiRequest<Question>(`/question/get/vo${queryString({ id })}`)
}

export async function createQuestion(bankId: number, payload: QuestionInput, official = false) {
  const path = official ? `/admin/question-banks/${bankId}/questions` : `/question-banks/${bankId}/questions`
  return apiRequest<number>(path, { method: 'POST', body: JSON.stringify(payload) })
}

export async function updateQuestion(id: number, payload: QuestionInput) {
  return apiRequest<boolean>(`/questions/${id}`, { method: 'PATCH', body: JSON.stringify(payload) })
}

export async function deleteQuestion(id: number) {
  return apiRequest<boolean>(`/questions/${id}`, { method: 'DELETE' })
}

export async function uploadQuestions(bankId: number, file: File) {
  const body = new FormData()
  body.append('file', file)
  return apiRequest<ImportTask>(`/question-banks/${bankId}/imports`, {
    method: 'POST',
    body,
    headers: { 'Idempotency-Key': crypto.randomUUID() },
  })
}

export async function getImportTask(taskId: number) {
  return apiRequest<ImportTask>(`/imports/${taskId}`)
}
