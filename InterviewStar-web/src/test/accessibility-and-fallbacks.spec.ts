import { defineComponent } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { sweepAdapter, useSweepNavigation } from '@/composables/useSweepNavigation'
import { appRoutes, createAppRouter } from '@/router'
import { useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'

describe('F7: 无障碍地标、减弱动效降级与全量路由完整性审计', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      const isArray =
        url.includes('/user/get/sign_in') ||
        url.includes('/users/me/weak-points') ||
        url.endsWith('/questions')
      return new Response(
        JSON.stringify({ code: 0, message: 'ok', data: isArray ? [] : {} }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      )
    })
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('提供键盘跳转到主要内容链接，且三大布局壳层均暴露 #main-content 主地标', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createAppRouter(createMemoryHistory())
    await router.push('/login')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })

    // AuthLayout
    const skipLink = wrapper.get('[data-testid="skip-to-main"]')
    expect(skipLink.attributes('href')).toBe('#main-content')
    expect(wrapper.find('main#main-content').exists()).toBe(true)

    // MainLayout
    const auth = useAuthStore()
    auth.setAuth('jwt-a11y', { id: 1, userName: '管理员', userRole: 'ADMIN' })
    await router.push('/')
    await flushPromises()
    expect(wrapper.find('main#main-content').exists()).toBe(true)

    // AdminLayout
    await router.push('/admin/dashboard')
    await flushPromises()
    expect(wrapper.find('main#main-content').exists()).toBe(true)

    wrapper.unmount()
  })

  it('开启 reducedMotion 减弱动效模式时，主题切换与路由转场均自动跳过 sweepPage 直接无感完成', async () => {
    const sweepSpy = vi.spyOn(sweepAdapter, 'run')

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-motion', { id: 2, userName: '候选人', userRole: 'USER' })

    const appearance = useAppearanceStore()
    appearance.setReducedMotion(true)
    expect(document.documentElement.dataset.reducedMotion).toBe('true')

    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    await router.isReady()

    const Harness = defineComponent({
      template:
        '<div>' +
        '<button data-testid="toggle-theme" type="button" @click="toggle">Toggle</button>' +
        '<button data-testid="go-profile" type="button" @click="go">Go</button>' +
        '</div>',
      setup() {
        const nav = useSweepNavigation()
        const toggle = (e: Event) => nav.toggleThemeWithSweep(e.currentTarget)
        const go = (e: Event) =>
          nav.navigateWithSweep('/profile', { trigger: e.currentTarget })
        return { toggle, go }
      },
    })

    const wrapper = mount(Harness, {
      global: { plugins: [pinia, router] },
    })

    // 1. 减弱动效下切换明暗不触发 sweepPage
    await wrapper.get('[data-testid="toggle-theme"]').trigger('click')
    await flushPromises()
    expect(appearance.theme).toBe('dark')
    expect(sweepSpy).not.toHaveBeenCalled()

    // 2. 减弱动效下路由跳转不触发 sweepPage
    await wrapper.get('[data-testid="go-profile"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/profile')
    expect(sweepSpy).not.toHaveBeenCalled()

    wrapper.unmount()
  })

  it('全站路由表全部叶子业务路由均已绑定真实业务组件，无任何占位视图残留', () => {
    const leafComponents: string[] = []
    for (const top of appRoutes) {
      for (const child of top.children ?? []) {
        if (child.redirect) continue
        const comp = child.component as { __name?: string; name?: string } | undefined
        const compName = comp?.__name || comp?.name || 'AnonymousComponent'
        leafComponents.push(`${top.path}/${child.path} -> ${compName}`)
        expect(compName).not.toContain('Placeholder')
      }
    }
    // 1 个登录页 + 12 个 C 端业务路由 + 4 个管理员业务路由 = 17 条真实业务视图路由
    expect(leafComponents).toHaveLength(17)
  })
})
