import { apiRequest } from './client'
import type {
  AdminDashboardOverview,
  AdminOperationLog,
  AdminOperationLogQuery,
  ManagedUser,
  Page,
  UserCreateInput,
  UserQuery,
  UserUpdateInput,
} from './types'

export async function getAdminOverview(): Promise<AdminDashboardOverview> {
  return apiRequest<AdminDashboardOverview>('/admin/dashboard/overview')
}

export async function listAdminOperationLogs(
  query: AdminOperationLogQuery,
): Promise<Page<AdminOperationLog>> {
  return apiRequest<Page<AdminOperationLog>>('/admin/operation-logs/list', {
    method: 'POST',
    body: JSON.stringify(query),
  })
}

export async function listUsers(query: UserQuery): Promise<Page<ManagedUser>> {
  return apiRequest<Page<ManagedUser>>('/user/list/page/vo', {
    method: 'POST',
    body: JSON.stringify(query),
  })
}

export async function createUser(payload: UserCreateInput): Promise<number> {
  return apiRequest<number>('/user/add', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function updateUser(payload: UserUpdateInput): Promise<boolean> {
  return apiRequest<boolean>('/user/update', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function deleteUser(id: number): Promise<boolean> {
  return apiRequest<boolean>('/user/delete', {
    method: 'POST',
    body: JSON.stringify({ id }),
  })
}
