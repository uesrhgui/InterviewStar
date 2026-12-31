import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent } from 'vue'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import MarkdownViewer from '@/components/common/MarkdownViewer.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'

describe('layouts & common components', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      const isArrayEndpoint =
        url.includes('/user/get/sign_in') ||
        url.includes('/users/me/weak-points') ||
        url.endsWith('/questions')
      return new Response(
        JSON.stringify({ code: 0, message: 'ok', data: isArrayEndpoint ? [] : {} }),
        {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        },
      )
    })
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('C 端常规页展示悬浮顶栏与底部 GlassTabBar，进入沉浸页自动隐藏底栏', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-u1', {
      id: 8,
      userName: '测试候选人',
      userRole: 'USER',
      memberExpireAt: '2099-01-01T00:00:00Z',
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: { GlassToaster: true },
      },
    })

    expect(wrapper.text()).toContain('InterviewStar')
    expect(wrapper.text()).toContain('测试候选人')
    expect(wrapper.find('[data-testid="main-tabbar"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="enter-admin-btn"]').exists()).toBe(false)

    await router.push('/interviews/42')
    await flushPromises()
    expect(wrapper.find('[data-testid="main-tabbar"]').exists()).toBe(false)

    wrapper.unmount()
  })

  it('管理员显示管理台入口，进入 AdminLayout 后展示四项管理导航并支持返回工作台', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-admin', {
      id: 1,
      userName: '超级管理员',
      userRole: 'ADMIN',
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: { GlassToaster: true },
      },
    })

    expect(wrapper.find('[data-testid="enter-admin-btn"]').exists()).toBe(true)

    await router.push('/admin/dashboard')
    await flushPromises()
    expect(wrapper.text()).toContain('管理员驾驶舱')
    expect(wrapper.text()).toContain('系统总览')
    expect(wrapper.text()).toContain('题库与题目运营')
    expect(wrapper.text()).toContain('用户管理')
    expect(wrapper.text()).toContain('操作审计日志')

    await wrapper.get('[data-testid="back-to-workspace-btn"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/')

    wrapper.unmount()
  })

  it('MarkdownViewer 正常渲染代码块并拦截原始 HTML 标签与危险链接 XSS', () => {
    const wrapper = mount(MarkdownViewer, {
      props: {
        content:
          '### 并发考察\n\n```java\nfinal int count = 1;\n```\n\n[危险链接](javascript:alert(1))\n\n<img src=x onerror="alert(1)"><script>alert(2)</script>',
      },
    })

    expect(wrapper.text()).toContain('并发考察')
    expect(wrapper.find('pre.hljs').exists()).toBe(true)
    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.find('a[href^="javascript:"]').exists()).toBe(false)
  })

  it('右上角头像下拉菜单包含“关于作者”并支持新窗口跳转 http://www.junnote.cn', async () => {
    const openSpy = vi.spyOn(window, 'open').mockImplementation(() => null)
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-u2', {
      id: 18,
      userName: '测试同学',
      userRole: 'USER',
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    await router.isReady()

    const GlassMenuStub = defineComponent({
      props: ['items'],
      emits: ['select'],
      template: `
        <div data-testid="account-menu-stub">
          <button
            v-for="it in items"
            :key="it.value"
            type="button"
            :data-testid="'menu-item-' + it.value"
            @click="$emit('select', it.value)"
          >
            {{ it.label }}
          </button>
        </div>
      `,
    })

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: { GlassToaster: true, GlassMenu: GlassMenuStub },
      },
    })
    await flushPromises()

    const aboutBtn = wrapper.get('[data-testid="menu-item-about-author"]')
    expect(aboutBtn.text()).toBe('关于作者')
    await aboutBtn.trigger('click')

    expect(openSpy).toHaveBeenCalledWith(
      'http://www.junnote.cn',
      '_blank',
      'noopener,noreferrer',
    )

    wrapper.unmount()
  })
})
