import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import DashboardView from '@/views/dashboard/DashboardView.vue'
import ProfileView from '@/views/profile/ProfileView.vue'
import SignInHeatmapSvg from '@/components/charts/SignInHeatmapSvg.vue'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { getTodayDayOfYear } from '@/stores/signIn'

function okJson(data: unknown) {
  return new Response(JSON.stringify({ code: 0, message: 'ok', data }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('F2: 成长工作台与个人中心', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('DashboardView 并行聚合额度、打卡、薄弱点、历史与官方题库并展示 E2 求职计划', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-u', {
      id: 9,
      userName: '后端冲刺生',
      userRole: 'USER',
    })

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.includes('/membership/me')) {
        return okJson({
          memberActive: true,
          memberExpireAt: '2027-01-25T10:00:00Z',
          usageMonth: '2026-12-01',
          monthlyInterviewUsed: 1,
          monthlyInterviewLimit: 3,
          monthlyInterviewRemaining: 2,
          memberMonthlyInterviews: 3,
          unlimited: false,
          planCode: 'monthly',
          planName: '面试会员',
          priceFen: 1990,
          durationDays: 30,
          mockPaymentEnabled: true,
        })
      }
      if (url.includes('/user/get/sign_in')) {
        return okJson([10, 11, 12])
      }
      if (url.includes('/interviews')) {
        return okJson({
          records: [
            {
              id: 101,
              position: 'Java 高并发后端',
              status: 'COMPLETED',
              overallScore: 86,
              overallLevel: '优秀',
              createdAt: '2026-12-26T10:00:00Z',
            },
          ],
          total: 1,
          current: 1,
          size: 6,
        })
      }
      if (url.includes('/users/me/weak-points')) {
        return okJson([
          {
            id: 1,
            topic: 'Redis 缓存穿透与击穿',
            latestScore: 58,
            hitCount: 3,
            wrongCount: 2,
            lastSeen: '2026-12-26',
          },
        ])
      }
      if (url.includes('/question-banks')) {
        return okJson({
          records: [
            {
              id: 5,
              title: 'Java 核心八股与并发进阶',
              description: '涵盖 JVM、JUC 与分布式锁高频考点',
              ownerType: 'SYSTEM',
              visibility: 'PUBLIC',
              status: 'READY',
              memberOnly: true,
              accessible: true,
            },
          ],
          total: 1,
          current: 1,
          size: 6,
        })
      }
      return okJson(true)
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    await router.isReady()

    const wrapper = mount(DashboardView, {
      global: { plugins: [pinia, router] },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="dashboard-greeting"]').text()).toContain('后端冲刺生')
    expect(wrapper.get('[data-testid="dashboard-quota-summary"]').text()).toContain('已用 1 / 3 次')
    expect(wrapper.text()).toContain('Redis 缓存穿透与击穿')
    expect(wrapper.text()).toContain('Java 高并发后端')
    expect(wrapper.text()).toContain('Java 核心八股与并发进阶')
    expect(wrapper.get('[data-testid="study-target-role"]').text()).toContain('Java / AI 后端工程师')

    wrapper.unmount()
  })

  it('ProfileView 对接 /user/edit 保存完整资料并正确渲染年度签到热力图', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-u', {
      id: 9,
      userName: '原昵称',
      userRole: 'USER',
      email: 'old@example.com',
      expertiseDirection: 'Java',
    })

    const editPayloads: unknown[] = []
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.endsWith('/user/edit')) {
        editPayloads.push(JSON.parse(String(init?.body || '{}')))
        return okJson(true)
      }
      if (url.endsWith('/user/get/login')) {
        return okJson({
          id: 9,
          userName: '新昵称',
          userRole: 'USER',
          email: 'old@example.com',
          expertiseDirection: 'Java',
        })
      }
      if (url.includes('/user/get/sign_in')) {
        return okJson([1, 2, 3, 5])
      }
      if (url.includes('/users/me/weak-points')) {
        return okJson([])
      }
      return okJson(true)
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/profile')
    await router.isReady()

    const wrapper = mount(ProfileView, {
      global: { plugins: [pinia, router] },
    })
    await flushPromises()

    const saveBtn = wrapper.get('[data-testid="save-profile-btn"]')
    await saveBtn.trigger('click')
    await flushPromises()

    expect(editPayloads.length).toBe(1)
    expect(editPayloads[0]).toMatchObject({
      email: 'old@example.com',
      expertiseDirection: 'Java',
    })

    const heatmap = mount(SignInHeatmapSvg, {
      props: {
        year: 2026,
        signedDays: [1, 2, 3, 10, 11],
      },
    })
    expect(heatmap.text()).toContain('5')
    expect(heatmap.text()).toContain('最长连续')
    expect(heatmap.text()).toContain('3')
    expect(heatmap.findAll('rect').length).toBe(365)

    heatmap.unmount()
    wrapper.unmount()
  })

  it('打卡状态全站联动，且退出重新登录后根据后端签到记录保持已打卡禁用态', async () => {
    const today = getTodayDayOfYear()
    let backendSignedDays: number[] = [1, 2]
    let addSignInCalls = 0

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.endsWith('/user/add/sign_in')) {
        addSignInCalls += 1
        if (!backendSignedDays.includes(today)) {
          backendSignedDays = [...backendSignedDays, today]
        }
        return okJson(true)
      }
      if (url.includes('/user/get/sign_in')) {
        return okJson(backendSignedDays)
      }
      if (url.includes('/users/me/weak-points')) {
        return okJson([])
      }
      if (url.includes('/membership/me')) {
        return okJson({
          memberActive: false,
          monthlyInterviewUsed: 0,
          monthlyInterviewLimit: 1,
          monthlyInterviewRemaining: 1,
          unlimited: false,
        })
      }
      if (url.includes('/interviews') || url.includes('/question-banks')) {
        return okJson({ records: [], total: 0, current: 1, size: 6 })
      }
      return okJson(true)
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-1', { id: 9, userName: '打卡用户', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })
    await flushPromises()

    // 初始未打卡：顶栏与工作台按钮均可点击
    const navBtn = wrapper.get('[data-testid="navbar-signin-btn"]')
    expect(navBtn.text()).toContain('打卡')
    expect((navBtn.element as HTMLButtonElement).disabled).toBe(false)
    expect(wrapper.get('[data-testid="dashboard-signin-btn"]').text()).toContain('立即每日打卡')

    // 点击顶栏打卡 -> 工作台打卡按钮同步变为已打卡禁用态
    await navBtn.trigger('click')
    await flushPromises()

    expect(addSignInCalls).toBe(1)
    expect(wrapper.get('[data-testid="navbar-signin-btn"]').text()).toContain('已打卡')
    expect((wrapper.get('[data-testid="navbar-signin-btn"]').element as HTMLButtonElement).disabled).toBe(true)
    expect(wrapper.get('[data-testid="dashboard-signin-btn"]').text()).toContain('今日已完成打卡')
    expect((wrapper.get('[data-testid="dashboard-signin-btn"]').element as HTMLButtonElement).disabled).toBe(true)

    // 模拟退出登录并重新登录同一账号 -> 从后端 /user/get/sign_in 恢复今日已打卡禁用态
    await auth.logoutSession()
    await router.push('/login')
    await flushPromises()

    auth.setAuth('token-2', { id: 9, userName: '打卡用户', userRole: 'USER' })
    await router.push('/')
    await flushPromises()

    expect(wrapper.get('[data-testid="navbar-signin-btn"]').text()).toContain('已打卡')
    expect((wrapper.get('[data-testid="navbar-signin-btn"]').element as HTMLButtonElement).disabled).toBe(true)
    expect(wrapper.get('[data-testid="dashboard-signin-btn"]').text()).toContain('今日已完成打卡')
    expect((wrapper.get('[data-testid="dashboard-signin-btn"]').element as HTMLButtonElement).disabled).toBe(true)

    wrapper.unmount()
  })

  it('DashboardView 求职冲刺目标支持本地旧数据静默上云与弹窗云端编辑保存', async () => {
    localStorage.setItem(
      'is_practice_local_v1_41',
      JSON.stringify({
        favorites: [1],
        target: {
          targetRole: '分布式系统架构师',
          targetDate: '2027-05-01',
          dailyGoal: 9,
        },
      }),
    )

    const savedGoals: Array<{ targetRole: string; targetDate: string | null; dailyGoal: number }> = []
    let currentGoal = {
      configured: false,
      targetRole: 'Java / AI 后端工程师',
      targetDate: null as string | null,
      dailyGoal: 5,
    }

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.endsWith('/user/study-goal') && init?.method === 'PUT') {
        const body = JSON.parse(String(init.body || '{}'))
        savedGoals.push(body)
        currentGoal = {
          configured: true,
          targetRole: body.targetRole,
          targetDate: body.targetDate ?? null,
          dailyGoal: body.dailyGoal,
        }
        return okJson(currentGoal)
      }
      if (url.endsWith('/user/study-goal')) {
        return okJson(currentGoal)
      }
      if (url.includes('/user/get/sign_in') || url.includes('/users/me/weak-points')) {
        return okJson([])
      }
      if (url.includes('/interviews') || url.includes('/question-banks')) {
        return okJson({ records: [], total: 0, current: 1, size: 6 })
      }
      return okJson({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-goal', { id: 41, userName: '目标测试员', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    await router.isReady()

    const wrapper = mount(DashboardView, {
      global: {
        plugins: [pinia, router],
        stubs: {
          AppDialog: {
            props: ['modelValue'],
            template: '<div v-if="modelValue"><slot /><slot name="actions" /></div>',
          },
        },
      },
    })
    await flushPromises()

    // 验证旧本地自定义目标已自动迁移上云并移除“本地记录”文案
    expect(savedGoals.length).toBe(1)
    expect(savedGoals[0]?.targetRole).toBe('分布式系统架构师')
    expect(wrapper.get('[data-testid="study-target-role"]').text()).toBe('分布式系统架构师')
    expect(wrapper.get('[data-testid="study-target-sync-badge"]').text()).toBe('云端已同步')
    expect(wrapper.text()).not.toContain('本地记录')

    // 打开编辑弹窗并提交新目标
    await wrapper.get('[data-testid="edit-target-btn"]').trigger('click')
    await flushPromises()
    await wrapper.get('input[name="targetRole"]').setValue('AI Agent 平台工程师')
    await wrapper.get('[data-testid="save-target-btn"]').trigger('click')
    await flushPromises()

    expect(savedGoals.length).toBe(2)
    expect(savedGoals[1]?.targetRole).toBe('AI Agent 平台工程师')
    expect(wrapper.get('[data-testid="study-target-role"]').text()).toBe('AI Agent 平台工程师')

    wrapper.unmount()
  })
})
