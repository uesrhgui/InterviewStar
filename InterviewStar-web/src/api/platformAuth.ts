import { apiRequest } from './client'
import type { LoginUser } from './types'

export async function login(userAccount: string, userPassword: string): Promise<LoginUser> {
  return apiRequest<LoginUser>('/user/login', {
    method: 'POST',
    body: JSON.stringify({ userAccount, userPassword }),
  })
}

export async function register(userAccount: string, userPassword: string, checkPassword: string): Promise<number> {
  return apiRequest<number>('/user/register', {
    method: 'POST',
    body: JSON.stringify({ userAccount, userPassword, checkPassword }),
  })
}

export async function getCurrentUser(): Promise<LoginUser> {
  return apiRequest<LoginUser>('/user/get/login')
}

export async function logout(): Promise<void> {
  await apiRequest<boolean>('/user/logout', { method: 'POST' })
}

export async function signIn(): Promise<boolean> {
  return apiRequest<boolean>('/user/add/sign_in', { method: 'POST' })
}

export async function getSignInDays(year?: number): Promise<number[]> {
  return apiRequest<number[]>(`/user/get/sign_in${year ? `?year=${year}` : ''}`)
}

export async function updateMyProfile(payload: { userName?: string; userAvatar?: string; userProfile?: string }): Promise<boolean> {
  return apiRequest<boolean>('/user/update/my', { method: 'POST', body: JSON.stringify(payload) })
}
