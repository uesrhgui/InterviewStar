import { apiRequest, queryString } from './client'
import type {
  Page,
  PracticeCollectionItem,
  PracticeCollectionQuery,
  PracticeSummary,
  QuestionPracticeDetail,
  QuestionPracticeState,
  QuestionPracticeUpdateInput,
} from './types'

export async function getPracticeSummary(): Promise<PracticeSummary> {
  return apiRequest<PracticeSummary>('/practice/summary')
}

export async function queryPracticeStates(questionIds: number[]): Promise<QuestionPracticeState[]> {
  return apiRequest<QuestionPracticeState[]>('/practice/states/query', {
    method: 'POST',
    body: JSON.stringify({ questionIds }),
  })
}

export async function getQuestionPractice(questionId: number): Promise<QuestionPracticeDetail> {
  return apiRequest<QuestionPracticeDetail>(`/practice/questions/${questionId}`)
}

export async function updateQuestionPractice(
  questionId: number,
  payload: QuestionPracticeUpdateInput,
): Promise<QuestionPracticeDetail> {
  return apiRequest<QuestionPracticeDetail>(`/practice/questions/${questionId}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}

export async function listPracticeCollections(
  params: PracticeCollectionQuery,
): Promise<Page<PracticeCollectionItem>> {
  return apiRequest<Page<PracticeCollectionItem>>(
    `/practice/collections${queryString({
      type: params.type,
      keyword: params.keyword?.trim() || undefined,
      page: params.page ?? 1,
      size: params.size ?? 20,
    })}`,
  )
}
