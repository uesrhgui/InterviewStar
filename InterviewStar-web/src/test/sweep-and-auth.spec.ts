import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { sweepAdapter } from '@/composables/useSweepNavigation'
import { createAppRouter } from '@/router'
import { useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'

describe('F2: sweepPage 过渡与登录/注册舞台', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('点击顶栏明暗切换按钮触发 sweepPage 扫幕并切换日光/星夜模式', async () => {
    const sweepSpy = vi.spyOn(sweepAdapter, 'run').mockImplementation((options) => {
      void options.change()
      return true
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createAppRouter(createMemoryHistory())
    await router.push('/login')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })

    const appearance = useAppearanceStore()
    expect(appearance.theme).toBe('light')

    await wrapper.get('[data-testid="theme-sweep-toggle"]').trigger('click')
    await flushPromises()

    expect(sweepSpy).toHaveBeenCalledTimes(1)
    expect(sweepSpy.mock.calls[0]?.[0].tune).toBeUndefined()
    expect(appearance.theme).toBe('dark')
    expect(document.documentElement.classList.contains('dark')).toBe(true)

    await wrapper.get('[data-testid="theme-sweep-toggle"]').trigger('click')
    await flushPromises()
    expect(sweepSpy).toHaveBeenCalledTimes(2)
    expect(appearance.theme).toBe('light')

    wrapper.unmount()
  })

  it('登录成功调用 /user/login、触发 sweepPage 扫幕并进入目标页面', async () => {
    const sweepSpy = vi.spyOn(sweepAdapter, 'run').mockImplementation((options) => {
      void Promise.resolve(options.work).then(() => options.change())
      return true
    })

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.endsWith('/user/login') || url.endsWith('/user/get/login')) {
        return new Response(
          JSON.stringify({
            code: 0,
            message: 'ok',
            data: {
              id: 7,
              userAccount: 'juntroy',
              userName: '面试星用户',
              userRole: 'USER',
              token: 'jwt-valid-token',
              expiresIn: 86400,
            },
          }),
          { status: 200 },
        )
      }
      if (url.includes('/user/get/sign_in') || url.includes('/users/me/weak-points')) {
        return new Response(JSON.stringify({ code: 0, message: 'ok', data: [] }), { status: 200 })
      }
      return new Response(
        JSON.stringify({ code: 0, message: 'ok', data: { records: [], total: 0, current: 1, size: 6 } }),
        { status: 200 },
      )
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createAppRouter(createMemoryHistory())
    await router.push('/login?redirect=/profile')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })

    await wrapper.get('input[name="userAccount"]').setValue('juntroy')
    await wrapper.get('input[name="userPassword"]').setValue('secret1234')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    const auth = useAuthStore()
    expect(auth.token).toBe('jwt-valid-token')
    expect(auth.displayName).toBe('面试星用户')
    expect(sweepSpy).toHaveBeenCalledTimes(1)
    expect(router.currentRoute.value.path).toBe('/profile')

    wrapper.unmount()
  })

  it('短密码提交时在前端拦截且表单内不渲染重复提示框', async () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch')
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createAppRouter(createMemoryHistory())
    await router.push('/login')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })

    await wrapper.get('input[name="userAccount"]').setValue('testuser')
    await wrapper.get('input[name="userPassword"]').setValue('12345')
    await wrapper.get('form').trigger('submit')
    await flushPromises()

    expect(fetchSpy).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="auth-error-message"]').exists()).toBe(false)

    wrapper.unmount()
  })

  it('登录页轮播采用 72% 窄卡、左右渐隐漏边与 4 卡无缝循环配置', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createAppRouter(createMemoryHistory())
    await router.push('/login')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })

    const carousel = wrapper.get('[data-testid="login-showcase-carousel"]')
    expect(carousel.attributes('style')).toContain('--glass-carousel-slide-size: 72%')
    expect(carousel.attributes('data-fade')).toBeDefined()
    expect(carousel.findAll('.glass-carousel-item')).toHaveLength(4)

    wrapper.unmount()
  })
})
