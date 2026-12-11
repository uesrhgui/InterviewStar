import { apiRequest } from './client'
import type { ManagedUser, Page, UserRole } from './types'

export interface UserQuery {
  id?: number
  userAccount?: string
  userName?: string
  userRole?: UserRole
  current: number
  pageSize: number
  sortField?: 'createTime'
  sortOrder?: 'ascend' | 'descend'
}

export interface UserCreateInput {
  userAccount: string
  userName?: string
  userAvatar?: string
  userRole: UserRole
}

export interface UserUpdateInput {
  id: number
  userName?: string
  userAvatar?: string
  userProfile?: string
  userRole: UserRole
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
