import type { ApiEnvelope } from './types'

const API_BASE = '/api/v1'

type TokenProvider = () => string | null
type UnauthorizedHandler = () => void

let tokenProvider: TokenProvider = () => localStorage.getItem('is_auth_token')
let unauthorizedHandler: UnauthorizedHandler = () => {
  localStorage.removeItem('is_auth_token')
  localStorage.removeItem('is_auth_user')
}

export function configureApiAuth(options: {
  getToken: TokenProvider
  onUnauthorized: UnauthorizedHandler
}) {
  tokenProvider = options.getToken
  unauthorizedHandler = options.onUnauthorized
}

export class ApiError extends Error {
  readonly status: number
  readonly code: number
  readonly traceId?: string

  constructor(message: string, status: number, code: number, traceId?: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.traceId = traceId
  }

  get isUnauthorized(): boolean {
    return this.status === 401 || this.code === 40100
  }

  get isMemberLocked(): boolean {
    return this.code === 40301
  }

  get isQuotaExceeded(): boolean {
    return this.code === 42901 || this.code === 42900
  }
}

export async function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = tokenProvider()
  const headers = new Headers(init.headers)
  if (token && !headers.has('Authorization')) {
    headers.set('Authorization', `Bearer ${token}`)
  }
  if (init.body && !(init.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }

  const response = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers,
  })

  const headerTraceId = response.headers.get('X-Trace-Id') ?? undefined
  let envelope: ApiEnvelope<T> | null = null
  try {
    envelope = (await response.json()) as ApiEnvelope<T>
  } catch {
    envelope = null
  }

  const traceId = envelope?.traceId ?? headerTraceId

  if (response.status === 401 || envelope?.code === 40100) {
    unauthorizedHandler()
  }

  if (!response.ok || !envelope || envelope.code !== 0) {
    throw new ApiError(
      envelope?.message || `请求失败（HTTP ${response.status}）`,
      response.status,
      envelope?.code ?? response.status,
      traceId,
    )
  }

  return envelope.data
}

export async function apiDownloadBlob(path: string): Promise<Blob> {
  const token = tokenProvider()
  const headers = new Headers()
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }

  const response = await fetch(`${API_BASE}${path}`, { headers })
  if (response.status === 401) {
    unauthorizedHandler()
  }
  if (!response.ok) {
    const traceId = response.headers.get('X-Trace-Id') ?? undefined
    throw new ApiError(`导出文件失败（HTTP ${response.status}）`, response.status, response.status, traceId)
  }
  return response.blob()
}

export function queryString(
  values: Record<string, string | number | boolean | undefined | null>,
): string {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(values)) {
    if (value !== undefined && value !== null && value !== '') {
      params.set(key, String(value))
    }
  }
  const serialized = params.toString()
  return serialized ? `?${serialized}` : ''
}
