import { apiRequest } from './client'
import type {
  AdminDashboardOverview,
  AdminOperationLog,
  AdminOperationLogQuery,
  Page,
} from './types'

export async function getAdminOverview() {
  return apiRequest<AdminDashboardOverview>('/admin/dashboard/overview')
}

export async function listAdminOperationLogs(query: AdminOperationLogQuery) {
  return apiRequest<Page<AdminOperationLog>>('/admin/operation-logs/list', {
    method: 'POST',
    body: JSON.stringify(query),
  })
}
