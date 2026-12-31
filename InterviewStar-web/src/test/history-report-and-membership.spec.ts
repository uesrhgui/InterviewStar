import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { sweepAdapter } from '@/composables/useSweepNavigation'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import type { MembershipOrder } from '@/api/types'

function jsonOk(data: unknown) {
  return new Response(JSON.stringify({ code: 0, message: 'ok', data }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

const GlassDialogStub = defineComponent({
  props: ['modelValue', 'title'],
  emits: ['update:modelValue'],
  template: `
    <div v-if="modelValue" data-testid="dialog-stub">
      <slot />
      <slot name="actions" />
    </div>
  `,
})

const GlassSlideToConfirmStub = defineComponent({
  props: ['label', 'onConfirm', 'onConfirmError', 'disabled'],
  template: `
    <button
      type="button"
      data-testid="slide-confirm-trigger"
      :disabled="disabled"
      @click="handleClick"
    >
      {{ label }}
    </button>
  `,
  methods: {
    async handleClick() {
      try {
        await (this.onConfirm as (() => Promise<void>) | undefined)?.()
      } catch (err) {
        ;(this.onConfirmError as ((e: unknown) => void) | undefined)?.(err)
      }
    },
  },
})

describe('F5: 面试历史档案、深度评估报告雷达图与会员权益中心', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('历史档案中心按时间轴分组渲染记录，支持岗位筛选、GlassDateReel 展开、导出 Markdown 与彻底删除', async () => {
    const now = new Date()
    const todayIso = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 10, 30).toISOString()
    const olderIso = '2026-10-01T14:20:00'

    let lastListUrl = ''
    let deletedId = 0
    let exportedCalled = false

    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:mock-markdown')
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.endsWith('/interviews/501/export')) {
        exportedCalled = true
        return new Response('# 面试报告\n\n综合得分 89', {
          status: 200,
          headers: { 'Content-Type': 'text/markdown' },
        })
      }
      if (url.endsWith('/interviews/502') && init?.method === 'DELETE') {
        deletedId = 502
        return jsonOk(true)
      }
      if (url.includes('/interviews')) {
        lastListUrl = url
        return jsonOk({
          records: [
            {
              id: 501,
              position: 'Java 架构师',
              status: 'COMPLETED',
              overallScore: 89,
              overallLevel: 'B',
              questionCount: 6,
              createdAt: todayIso,
            },
            {
              id: 502,
              position: '前端 Vue 工程师',
              status: 'TERMINATED',
              overallScore: 76,
              overallLevel: 'B',
              questionCount: 3,
              createdAt: olderIso,
            },
          ],
          total: 2,
          current: 1,
          size: 12,
        })
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-f5-1', { id: 31, userName: '候选人A', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassDialog: GlassDialogStub,
        },
      },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="history-total-count"]').text()).toBe('2')
    expect(wrapper.find('[data-testid="history-group-today"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="history-group-older"]').exists()).toBe(true)

    // 展开日期滚轮筛选面板
    await wrapper.get('[data-testid="toggle-date-reel-btn"]').trigger('click')
    expect(wrapper.find('[data-testid="history-date-reel-panel"]').exists()).toBe(true)

    // 按岗位关键词筛选
    await wrapper.get('input[name="historyPosition"]').setValue('Java')
    await wrapper.get('[data-testid="apply-history-filter-btn"]').trigger('click')
    await flushPromises()
    expect(lastListUrl).toContain('position=Java')

    // 导出 Markdown
    await wrapper.get('[data-testid="export-md-501"]').trigger('click')
    await flushPromises()
    expect(exportedCalled).toBe(true)

    // 删除记录
    await wrapper.get('[data-testid="delete-interview-502"]').trigger('click')
    await flushPromises()
    await wrapper.get('[data-testid="confirm-delete-history-btn"]').trigger('click')
    await flushPromises()

    expect(deletedId).toBe(502)
    expect(wrapper.get('[data-testid="history-total-count"]').text()).toBe('1')

    wrapper.unmount()
  })

  it('深度评估报告页渲染综合定级、五维 SVG 雷达图、逐题复盘与云端复习计划打卡，并拦截危险资源链接', async () => {
    let savedTopics: string[] = []
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.endsWith('/interviews/308/report/review-progress') && init?.method === 'PUT') {
        const body = JSON.parse(String(init.body || '{}')) as { completedTopics?: string[] }
        savedTopics = body.completedTopics ?? []
        return jsonOk(savedTopics)
      }
      if (url.endsWith('/interviews/308/report')) {
        return jsonOk({
          interviewId: 308,
          overallScore: 86.5,
          overallLevel: 'B',
          dimensionScore: {
            基础知识: 88,
            项目经验: 84,
            系统设计: 79,
            编程能力: 85,
            沟通表达: 92,
          },
          strengths: ['微服务边界与幂等额度预占阐述清晰'],
          weaknesses: ['分布式限流热点参数降级细节需补强'],
          report: {
            summary: '候选人整体工程素养优秀，具备独立设计高可用后端系统的潜力。',
          },
          reviewPlan: {
            weak_areas: [{ topic: 'Sentinel 热点限流', score: 62, priority: 'HIGH' }],
            study_plan: [
              {
                topic: 'Sentinel 令牌桶与热点参数',
                objective: '掌握集群流控与降级熔断源码',
                time_estimate: '3 小时',
                actions: ['阅读 ParamFlowSlot 源码', '完成压测验证'],
              },
            ],
            resources: [
              {
                title: 'Spring Cloud Alibaba 官方文档',
                type: 'doc',
                url: 'https://sca.aliyun.com/',
                desc: '官方权威参考',
              },
              {
                title: '危险恶意链接',
                type: 'trap',
                url: 'javascript:alert(1)',
                desc: '应被安全过滤不渲染 a 标签',
              },
            ],
          },
          completedTopics: [],
          createdAt: '2026-12-28T18:00:00',
        })
      }
      if (url.endsWith('/interviews/308')) {
        return jsonOk({
          id: 308,
          position: 'Java 微服务开发工程师',
          status: 'COMPLETED',
          createdAt: '2026-12-28T17:30:00',
        })
      }
      if (url.endsWith('/interviews/308/questions')) {
        return jsonOk([
          {
            id: 1,
            questionNo: 1,
            questionSnapshot: '请说明 **Redisson** 看门狗续期原理。',
            userAnswer: '默认 30s 锁超时，后台每 10s 续期一次。',
            score: 88,
            scoreStatus: 'SCORED',
            feedback: '回答准确完整。',
            keyPointsHit: ['30s 默认超时', '10s 定时续期'],
            keyPointsMissed: ['主从切换丢锁边界'],
          },
        ])
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-f5-2', { id: 32, userName: '候选人B', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews/308/report')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassDialog: GlassDialogStub,
        },
      },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="report-overall-score"]').text()).toBe('86.5')
    expect(wrapper.get('[data-testid="report-overall-level"]').text()).toContain('B 级')
    expect(wrapper.find('[data-testid="radar-chart"] svg polygon').exists()).toBe(true)
    expect(wrapper.text()).toContain('微服务边界与幂等额度预占阐述清晰')
    expect(wrapper.text()).toContain('Sentinel 令牌桶与热点参数')

    // 验证 https 链接正常渲染，javascript: 链接被拦截
    expect(wrapper.find('a[href="https://sca.aliyun.com/"]').exists()).toBe(true)
    expect(wrapper.find('a[href^="javascript:"]').exists()).toBe(false)

    // 验证复习计划勾选调用服务端 PUT /report/review-progress 并更新进度，无“本地打卡进度”残留
    expect(wrapper.text()).not.toContain('本地打卡进度')
    expect(wrapper.get('[data-testid="report-plan-progress-text"]').text()).toContain('已完成 0 / 1 (0%)')
    await wrapper.get('[data-testid="report-study-plan-card"] button[role="checkbox"]').trigger('click')
    await flushPromises()
    expect(savedTopics).toEqual(['plan-0'])
    expect(wrapper.get('[data-testid="report-plan-progress-text"]').text()).toContain('已完成 1 / 1 (100%)')

    wrapper.unmount()
  })

  it('会员中心支持创建订单、右滑确认模拟支付、触发 sweepPage 解锁并刷新服务端订单历史', async () => {
    const sweepSpy = vi.spyOn(sweepAdapter, 'run').mockImplementation((options) => {
      void options.change()
      return true
    })

    let paid = false
    const serverOrders: MembershipOrder[] = []

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.endsWith('/membership/me')) {
        return jsonOk({
          memberActive: paid,
          memberExpireAt: paid ? '2027-01-28T20:00:00' : undefined,
          usageMonth: '2026-12',
          monthlyInterviewUsed: 1,
          monthlyInterviewLimit: paid ? 3 : 1,
          monthlyInterviewRemaining: paid ? 2 : 0,
          memberMonthlyInterviews: 3,
          unlimited: false,
          planCode: 'monthly',
          planName: '面试星月度 VIP',
          priceFen: 1990,
          durationDays: 30,
          mockPaymentEnabled: true,
        })
      }
      if (url.includes('/membership/orders') && (!init?.method || init.method === 'GET')) {
        const parsed = new URL(url, 'http://localhost')
        const statusFilter = parsed.searchParams.get('status')
        const filtered = statusFilter
          ? serverOrders.filter((item) => item.status === statusFilter)
          : serverOrders
        return jsonOk({
          records: filtered,
          total: filtered.length,
          current: 1,
          size: 6,
        })
      }
      if (url.endsWith('/membership/orders') && init?.method === 'POST') {
        const created: MembershipOrder = {
          orderNo: 'ORD202612280001',
          planCode: 'monthly',
          planName: '面试星月度 VIP',
          amountFen: 1990,
          durationDays: 30,
          channel: 'MOCK',
          status: 'PENDING',
          createdAt: '2026-12-28T20:00:00',
        }
        serverOrders.unshift(created)
        return jsonOk(created)
      }
      if (url.endsWith('/membership/orders/ORD202612280001/mock-pay') && init?.method === 'POST') {
        paid = true
        serverOrders[0] = {
          ...serverOrders[0]!,
          status: 'PAID',
          paidAt: '2026-12-28T20:01:00',
        }
        return jsonOk({
          memberActive: true,
          memberExpireAt: '2027-01-28T20:00:00',
          usageMonth: '2026-12',
          monthlyInterviewUsed: 1,
          monthlyInterviewLimit: 3,
          monthlyInterviewRemaining: 2,
          memberMonthlyInterviews: 3,
          unlimited: false,
          planCode: 'monthly',
          planName: '面试星月度 VIP',
          priceFen: 1990,
          durationDays: 30,
          mockPaymentEnabled: true,
        })
      }
      if (url.endsWith('/user/get/login')) {
        return jsonOk({
          id: 35,
          userName: '新晋VIP用户',
          userRole: 'USER',
          memberExpireAt: '2027-01-28T20:00:00Z',
        })
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-f5-3', { id: 35, userName: '新晋VIP用户', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/membership')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassSlideToConfirm: GlassSlideToConfirmStub,
        },
      },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="membership-status-badge"]').text()).toContain('免费基础版')
    expect(wrapper.get('[data-testid="membership-order-history-card"]').text()).not.toContain('本地持久化记录')

    // 点击开通 VIP 创建订单
    await wrapper.get('[data-testid="create-vip-order-btn"]').trigger('click')
    await flushPromises()

    expect(wrapper.get('[data-testid="order-total-badge"]').text()).toContain('共 1 笔')
    expect(wrapper.get('[data-testid="order-status-ORD202612280001"]').text()).toBe('待支付')
    expect(wrapper.find('[data-testid="mock-checkout-card"]').exists()).toBe(true)

    // 触发滑动确认模拟支付
    await wrapper.get('[data-testid="slide-confirm-trigger"]').trigger('click')
    await flushPromises()

    expect(sweepSpy).toHaveBeenCalledTimes(1)
    expect(wrapper.get('[data-testid="membership-status-badge"]').text()).toContain('VIP 会员生效中')
    expect(wrapper.get('[data-testid="membership-quota-card"]').text()).toContain('剩余 2 / 3 次')
    expect(wrapper.get('[data-testid="order-status-ORD202612280001"]').text()).toBe('已支付')
    expect(wrapper.get('[data-testid="order-row-ORD202612280001"]').text()).toContain('支付于 2026-12-28 20:01')

    wrapper.unmount()
  })

  it('会员中心支持按状态筛选服务端订单列表并从待支付历史订单恢复收银台续付', async () => {
    const requestedOrderUrls: string[] = []
    const fixtures: MembershipOrder[] = [
      {
        orderNo: 'MS_PENDING_02',
        planCode: 'monthly',
        planName: '面试星月度 VIP',
        amountFen: 1990,
        durationDays: 30,
        channel: 'MOCK',
        status: 'PENDING',
        createdAt: '2026-12-30T19:30:00',
      },
      {
        orderNo: 'MS_PAID_01',
        planCode: 'monthly',
        planName: '面试星月度 VIP',
        amountFen: 1990,
        durationDays: 30,
        channel: 'MOCK',
        status: 'PAID',
        createdAt: '2026-11-30T10:00:00',
        paidAt: '2026-11-30T10:01:00',
      },
    ]

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.endsWith('/membership/me')) {
        return jsonOk({
          memberActive: false,
          usageMonth: '2026-12',
          monthlyInterviewUsed: 0,
          monthlyInterviewLimit: 1,
          monthlyInterviewRemaining: 1,
          memberMonthlyInterviews: 3,
          unlimited: false,
          planCode: 'monthly',
          planName: '面试星月度 VIP',
          priceFen: 1990,
          durationDays: 30,
          mockPaymentEnabled: true,
        })
      }
      if (url.includes('/membership/orders')) {
        requestedOrderUrls.push(url)
        const parsed = new URL(url, 'http://localhost')
        const statusFilter = parsed.searchParams.get('status')
        const filtered = statusFilter
          ? fixtures.filter((item) => item.status === statusFilter)
          : fixtures
        return jsonOk({
          records: filtered,
          total: filtered.length,
          current: 1,
          size: 6,
        })
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-f5-5', { id: 37, userName: '续付用户', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/membership')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassSlideToConfirm: GlassSlideToConfirmStub,
        },
      },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="order-total-badge"]').text()).toContain('共 2 笔')
    expect(wrapper.find('[data-testid="order-row-MS_PENDING_02"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="order-row-MS_PAID_01"]').exists()).toBe(true)

    await wrapper.get('[data-testid="order-filter-PENDING"]').trigger('click')
    await flushPromises()

    expect(requestedOrderUrls.some((u) => u.includes('status=PENDING'))).toBe(true)
    expect(wrapper.get('[data-testid="order-total-badge"]').text()).toContain('共 1 笔')
    expect(wrapper.find('[data-testid="order-row-MS_PAID_01"]').exists()).toBe(false)

    await wrapper.get('[data-testid="resume-order-MS_PENDING_02"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="mock-checkout-card"]').exists()).toBe(true)
    expect(wrapper.get('[data-testid="checkout-order-no"]').text()).toBe('MS_PENDING_02')

    wrapper.unmount()
  })

  it('当 mockPaymentEnabled 为 false 时显式提示模拟支付已关闭并禁用下单按钮', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async () =>
      jsonOk({
        memberActive: false,
        usageMonth: '2026-12',
        monthlyInterviewUsed: 0,
        monthlyInterviewLimit: 1,
        monthlyInterviewRemaining: 1,
        memberMonthlyInterviews: 3,
        unlimited: false,
        planCode: 'monthly',
        planName: '面试星月度 VIP',
        priceFen: 1990,
        durationDays: 30,
        mockPaymentEnabled: false,
      }),
    )

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-f5-4', { id: 36, userName: '普通用户', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/membership')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })
    await flushPromises()

    expect(wrapper.find('[data-testid="mock-payment-disabled-banner"]').exists()).toBe(true)
    const orderBtn = wrapper.get('[data-testid="create-vip-order-btn"]')
    expect(orderBtn.attributes('disabled')).toBeDefined()

    wrapper.unmount()
  })
})
