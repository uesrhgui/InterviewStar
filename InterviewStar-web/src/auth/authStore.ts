import { create } from 'zustand'
import type { LoginUser } from '../api/types'

interface AuthState {
  token: string | null
  user: LoginUser | null
  username: string | null
  setSession: (token: string, user: LoginUser) => void
  setUser: (user: LoginUser) => void
  clearAuth: () => void
}

function readUser(): LoginUser | null {
  const raw = localStorage.getItem('interviewstar_user')
  if (!raw) return null
  try {
    return JSON.parse(raw) as LoginUser
  } catch {
    return null
  }
}

export const useAuthStore = create<AuthState>((set) => ({
  token: localStorage.getItem('interviewstar_token') || localStorage.getItem('token'),
  user: readUser(),
  username: localStorage.getItem('username'),
  setSession: (token, user) => {
    localStorage.setItem('interviewstar_token', token)
    localStorage.setItem('token', token)
    localStorage.setItem('interviewstar_user', JSON.stringify(user))
    localStorage.setItem('username', user.userName || '')
    set({ token, user, username: user.userName || '' })
  },
  setUser: (user) => {
    localStorage.setItem('interviewstar_user', JSON.stringify(user))
    set({ user, username: user.userName || '' })
  },
  clearAuth: () => {
    localStorage.removeItem('interviewstar_token')
    localStorage.removeItem('token')
    localStorage.removeItem('interviewstar_user')
    localStorage.removeItem('username')
    set({ token: null, user: null, username: null })
  },
}))
