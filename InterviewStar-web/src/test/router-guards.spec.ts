import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'

describe('router guards', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('未登录访问受保护路由时跳转 /login 并携带 redirect', async () => {
    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews/new')
    await router.isReady()

    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/interviews/new')
  })

  it('已登录用户访问 /login 自动跳回工作台，普通用户访问 /admin/** 被拦截回首页', async () => {
    const auth = useAuthStore()
    auth.setAuth('token-user', {
      id: 10,
      userName: '求职同学',
      userRole: 'USER',
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/login')
    await router.isReady()
    expect(router.currentRoute.value.path).toBe('/')

    await router.push('/admin/dashboard')
    expect(router.currentRoute.value.path).toBe('/')
  })

  it('管理员可正常访问 /admin 并兼容 /admin/questions 旧书签重定向', async () => {
    const auth = useAuthStore()
    auth.setAuth('token-admin', {
      id: 1,
      userName: '平台管理员',
      userRole: 'ADMIN',
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin')
    await router.isReady()
    expect(router.currentRoute.value.path).toBe('/admin/dashboard')

    await router.push('/admin/questions')
    expect(router.currentRoute.value.path).toBe('/admin/banks')
  })

  it('仅存有 Token 时路由守卫自动拉取当前登录用户信息', async () => {
    localStorage.setItem('is_auth_token', 'persisted-jwt')
    setActivePinia(createPinia())

    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({
          code: 0,
          message: 'ok',
          data: { id: 2, userName: '自动恢复管理员', userRole: 'ADMIN' },
        }),
        { status: 200 },
      ),
    )

    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin/users')
    await router.isReady()

    const auth = useAuthStore()
    expect(auth.user?.userName).toBe('自动恢复管理员')
    expect(router.currentRoute.value.path).toBe('/admin/users')
  })
})
