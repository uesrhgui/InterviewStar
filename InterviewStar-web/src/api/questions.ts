import { apiRequest, queryString } from './client'
import type {
  BankScope,
  ImportTask,
  Page,
  Question,
  QuestionBank,
  QuestionBankCreateInput,
  QuestionBankUpdateInput,
  QuestionInput,
  QuestionSearchQuery,
} from './types'

export async function listBanks(
  scope: BankScope,
  keyword = '',
  page = 1,
  size = 20,
): Promise<Page<QuestionBank>> {
  return apiRequest<Page<QuestionBank>>(
    `/question-banks${queryString({ scope, keyword, page, size })}`,
  )
}

export async function getBank(id: number): Promise<QuestionBank> {
  return apiRequest<QuestionBank>(`/questionBank/get/vo${queryString({ id })}`)
}

export async function createBank(
  payload: QuestionBankCreateInput,
  official = false,
): Promise<number> {
  return apiRequest<number>(official ? '/questionBank/add' : '/question-banks', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function updateBank(
  id: number,
  payload: QuestionBankUpdateInput,
): Promise<boolean> {
  return apiRequest<boolean>(`/question-banks/${id}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })
}

export async function deleteBank(id: number): Promise<boolean> {
  return apiRequest<boolean>(`/question-banks/${id}`, { method: 'DELETE' })
}

export async function listBankQuestions(
  bankId: number,
  page = 1,
  size = 50,
  keyword = '',
): Promise<Page<Question>> {
  return apiRequest<Page<Question>>(
    `/question-banks/${bankId}/questions${queryString({ page, size, keyword })}`,
  )
}

export async function searchAccessibleQuestions(
  query: QuestionSearchQuery,
): Promise<Page<Question>> {
  return apiRequest<Page<Question>>('/question/search/page/vo', {
    method: 'POST',
    body: JSON.stringify(query),
  })
}

export async function getQuestion(id: number): Promise<Question> {
  return apiRequest<Question>(`/question/get/vo${queryString({ id })}`)
}

export async function createQuestion(
  bankId: number,
  payload: QuestionInput,
  official = false,
): Promise<number> {
  const path = official
    ? `/admin/question-banks/${bankId}/questions`
    : `/question-banks/${bankId}/questions`
  return apiRequest<number>(path, {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function updateQuestion(id: number, payload: QuestionInput): Promise<boolean> {
  return apiRequest<boolean>(`/questions/${id}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  })
}

export async function deleteQuestion(id: number): Promise<boolean> {
  return apiRequest<boolean>(`/questions/${id}`, { method: 'DELETE' })
}

export async function batchDeleteQuestions(questionIdList: number[]): Promise<boolean> {
  return apiRequest<boolean>('/question/delete/batch', {
    method: 'POST',
    body: JSON.stringify({ questionIdList }),
  })
}

function generateIdempotencyKey(): string {
  if (typeof globalThis.crypto?.randomUUID === 'function') {
    return globalThis.crypto.randomUUID()
  }
  const bytes = new Uint8Array(16)
  if (typeof globalThis.crypto?.getRandomValues === 'function') {
    globalThis.crypto.getRandomValues(bytes)
  } else {
    for (let i = 0; i < bytes.length; i += 1) {
      bytes[i] = Math.floor(Math.random() * 256)
    }
  }
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
}

export async function uploadQuestions(
  bankId: number,
  file: File,
  idempotencyKey = generateIdempotencyKey(),
): Promise<ImportTask> {
  const body = new FormData()
  body.append('file', file)
  return apiRequest<ImportTask>(`/question-banks/${bankId}/imports`, {
    method: 'POST',
    body,
    headers: { 'Idempotency-Key': idempotencyKey },
  })
}

export async function getImportTask(taskId: number): Promise<ImportTask> {
  return apiRequest<ImportTask>(`/imports/${taskId}`)
}
