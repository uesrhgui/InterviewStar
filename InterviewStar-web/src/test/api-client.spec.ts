import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, apiRequest, configureApiAuth, queryString } from '@/api/client'

describe('api/client', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('自动携带 Bearer Token 并解包 BaseResponse', async () => {
    configureApiAuth({
      getToken: () => 'jwt-demo-token',
      onUnauthorized: vi.fn(),
    })

    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({
          code: 0,
          message: 'ok',
          data: { status: 'UP' },
          traceId: 'trace-001',
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    )

    const result = await apiRequest<{ status: string }>('/system/ping', {
      method: 'POST',
      body: JSON.stringify({ ping: true }),
    })

    expect(result).toEqual({ status: 'UP' })
    expect(fetchMock).toHaveBeenCalledTimes(1)
    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/v1/system/ping')
    const headers = new Headers(init?.headers)
    expect(headers.get('Authorization')).toBe('Bearer jwt-demo-token')
    expect(headers.get('Content-Type')).toBe('application/json')
  })

  it('透传业务错误码 40301 / 42901 与 traceId', async () => {
    configureApiAuth({
      getToken: () => 'jwt-user',
      onUnauthorized: vi.fn(),
    })

    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          code: 40301,
          message: '会员专享内容未解锁',
          data: null,
          traceId: 'trace-vip-40301',
        }),
        { status: 403 },
      ),
    )

    await expect(apiRequest('/questionBank/get/vo?id=9')).rejects.toMatchObject({
      name: 'ApiError',
      status: 403,
      code: 40301,
      traceId: 'trace-vip-40301',
      isMemberLocked: true,
    })

    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          code: 42901,
          message: '本月 AI 面试额度已用完',
          data: null,
        }),
        { status: 429, headers: { 'X-Trace-Id': 'header-trace-429' } },
      ),
    )

    try {
      await apiRequest('/interviews', { method: 'POST', body: '{}' })
      expect.unreachable()
    } catch (error) {
      expect(error).toBeInstanceOf(ApiError)
      const apiErr = error as ApiError
      expect(apiErr.isQuotaExceeded).toBe(true)
      expect(apiErr.traceId).toBe('header-trace-429')
    }
  })

  it('遇到 401 或 40100 时触发未授权清理回调', async () => {
    const onUnauthorized = vi.fn()
    configureApiAuth({
      getToken: () => 'expired-token',
      onUnauthorized,
    })

    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({
          code: 40100,
          message: '未登录',
          data: null,
        }),
        { status: 401 },
      ),
    )

    await expect(apiRequest('/user/get/login')).rejects.toBeInstanceOf(ApiError)
    expect(onUnauthorized).toHaveBeenCalledTimes(1)
  })

  it('上传 FormData 时不覆盖 Content-Type，并正确序列化 queryString', async () => {
    configureApiAuth({
      getToken: () => null,
      onUnauthorized: vi.fn(),
    })

    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ code: 0, message: 'ok', data: { id: 1 } }), { status: 200 }),
    )

    const formData = new FormData()
    formData.append('file', new Blob(['hello']), 'q.md')
    await apiRequest('/question-banks/1/imports', { method: 'POST', body: formData })

    const headers = new Headers(fetchMock.mock.calls[0]?.[1]?.headers)
    expect(headers.has('Content-Type')).toBe(false)
    expect(queryString({ scope: 'OFFICIAL', keyword: '', page: 1, empty: undefined })).toBe(
      '?scope=OFFICIAL&page=1',
    )
  })
})
