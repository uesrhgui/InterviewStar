import { useAuthStore } from '../auth/authStore'

const API_BASE = '/api/v1'

export class ApiError extends Error {
  status: number
  code: number

  constructor(message: string, status: number, code: number) {
    super(message)
    this.status = status
    this.code = code
  }
}

interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
  traceId?: string
}

export async function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = useAuthStore.getState().token
  const headers = new Headers(init.headers)
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (init.body && !(init.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }

  const response = await fetch(`${API_BASE}${path}`, { ...init, headers })
  let envelope: ApiEnvelope<T> | null = null
  try {
    envelope = await response.json() as ApiEnvelope<T>
  } catch {
    envelope = null
  }

  if (response.status === 401 || envelope?.code === 40100) {
    useAuthStore.getState().clearAuth()
  }
  if (!response.ok || !envelope || envelope.code !== 0) {
    throw new ApiError(envelope?.message || `请求失败（${response.status}）`, response.status, envelope?.code ?? response.status)
  }
  return envelope.data
}

export function queryString(values: Record<string, string | number | undefined | null>): string {
  const params = new URLSearchParams()
  Object.entries(values).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') params.set(key, String(value))
  })
  const text = params.toString()
  return text ? `?${text}` : ''
}
