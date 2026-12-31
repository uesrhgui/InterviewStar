import { apiRequest, queryString } from './client'
import type {
  LoginUser,
  UserEditInput,
  UserPasswordUpdateInput,
  UserStudyGoal,
  UserStudyGoalInput,
  UserUpdateMyInput,
} from './types'

export async function login(userAccount: string, userPassword: string): Promise<LoginUser> {
  return apiRequest<LoginUser>('/user/login', {
    method: 'POST',
    body: JSON.stringify({ userAccount, userPassword }),
  })
}

export async function register(
  userAccount: string,
  userPassword: string,
  checkPassword: string,
): Promise<number> {
  return apiRequest<number>('/user/register', {
    method: 'POST',
    body: JSON.stringify({ userAccount, userPassword, checkPassword }),
  })
}

export async function logout(): Promise<boolean> {
  return apiRequest<boolean>('/user/logout', { method: 'POST' })
}

export async function getCurrentUser(): Promise<LoginUser> {
  return apiRequest<LoginUser>('/user/get/login')
}

export async function updateMyProfile(payload: UserUpdateMyInput): Promise<boolean> {
  return apiRequest<boolean>('/user/update/my', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function editCurrentUser(payload: UserEditInput): Promise<boolean> {
  return apiRequest<boolean>('/user/edit', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function updateMyPassword(payload: UserPasswordUpdateInput): Promise<boolean> {
  return apiRequest<boolean>('/user/update/password', {
    method: 'POST',
    body: JSON.stringify(payload),
  })
}

export async function addSignIn(): Promise<boolean> {
  return apiRequest<boolean>('/user/add/sign_in', { method: 'POST' })
}

export async function getSignInDays(year?: number): Promise<number[]> {
  return apiRequest<number[]>(`/user/get/sign_in${queryString({ year })}`)
}

export async function getStudyGoal(): Promise<UserStudyGoal> {
  return apiRequest<UserStudyGoal>('/user/study-goal')
}

export async function updateStudyGoal(payload: UserStudyGoalInput): Promise<UserStudyGoal> {
  return apiRequest<UserStudyGoal>('/user/study-goal', {
    method: 'PUT',
    body: JSON.stringify(payload),
  })
}
