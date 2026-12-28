import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'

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

const GlassSheetStub = defineComponent({
  props: ['modelValue', 'title'],
  emits: ['update:modelValue'],
  template: `
    <div v-if="modelValue" data-testid="sheet-stub">
      <slot />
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

describe('F6: 管理员玻璃驾驶舱（权限守卫、系统总览、题库运营、用户管理与审计日志）', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('普通用户访问 /admin/* 被角色守卫拦截并重定向回工作台首页', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async () => jsonOk({}))

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-normal-user', {
      id: 50,
      userAccount: 'normal_user',
      userName: '普通候选人',
      userRole: 'USER',
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin/users')
    await router.isReady()

    expect(router.currentRoute.value.path).toBe('/')
  })

  it('系统总览大屏渲染六大指标域、平台配额参数、最近写操作流并支持手动刷新', async () => {
    let overviewFetchCount = 0
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.endsWith('/admin/dashboard/overview')) {
        overviewFetchCount += 1
        return jsonOk({
          users: {
            total: 128,
            active: 120,
            disabled: 3,
            admins: 2,
            vip: 46,
            expiredVip: 12,
            banned: 5,
            newThisMonth: 24,
          },
          content: {
            totalBanks: 18,
            officialBanks: 8,
            personalBanks: 10,
            readyBanks: 16,
            draftBanks: 2,
            memberBanks: 3,
            totalQuestions: 640,
            officialQuestions: 420,
            personalQuestions: 220,
            memberQuestions: 150,
            newBanksThisMonth: 4,
            newQuestionsThisMonth: 95,
          },
          interviews: {
            total: 310,
            thisMonth: 68,
            active: 4,
            completed: 260,
            terminated: 28,
            interrupted: 12,
            failed: 6,
            reports: 275,
            weakPoints: 490,
          },
          membership: {
            vipUsers: 46,
            conversionRate: 35.94,
            paidOrders: 52,
            paidOrdersThisMonth: 15,
            paidRevenueFen: 103480,
            paidRevenueThisMonthFen: 29850,
            pendingOrders: 3,
          },
          imports: {
            total: 42,
            processing: 1,
            success: 36,
            partialSuccess: 3,
            failed: 2,
          },
          audit: {
            total: 185,
            today: 9,
            thisMonth: 74,
            failedToday: 1,
          },
          platform: {
            freeMonthlyInterviews: 1,
            memberMonthlyInterviews: 3,
            registrationGiftDays: 30,
            mockPaymentEnabled: true,
          },
          recentOperations: [
            {
              id: 9001,
              adminId: 1,
              adminAccount: 'admin',
              action: 'CREATE',
              resourceType: 'QUESTION_BANK',
              resourceId: '8',
              description: '创建官方高并发题库',
              requestMethod: 'POST',
              requestPath: '/api/v1/questionBank/add',
              resultStatus: 'SUCCESS',
              durationMs: 24,
              createdAt: '2026-12-28T19:30:00',
            },
          ],
          generatedAt: '2026-12-28T19:31:00',
        })
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-admin', { id: 1, userAccount: 'admin', userName: '超级管理员', userRole: 'ADMIN' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin/dashboard')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="overview-users-card"]').text()).toContain('128')
    expect(wrapper.get('[data-testid="overview-content-card"]').text()).toContain('640')
    expect(wrapper.get('[data-testid="overview-membership-card"]').text()).toContain('¥1034.80')
    expect(wrapper.get('[data-testid="overview-membership-card"]').text()).toContain('35.94%')
    expect(wrapper.get('[data-testid="overview-recent-ops"]').text()).toContain('创建官方高并发题库')

    await wrapper.get('[data-testid="refresh-overview-btn"]').trigger('click')
    await flushPromises()
    expect(overviewFetchCount).toBe(2)

    wrapper.unmount()
  })

  it('官方题库与题目运营台支持创建官方题库、新增官方题目及批量删除题目', async () => {
    let createdBankTitle = ''
    let createdQuestionTitle = ''
    let batchDeletedIds: number[] = []

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.includes('/question-banks?scope=OFFICIAL')) {
        return jsonOk({
          records: [
            {
              id: 11,
              title: 'JVM 核心调优题库',
              ownerType: 'SYSTEM',
              visibility: 'PUBLIC',
              status: 'READY',
              memberOnly: true,
            },
          ],
          total: 1,
          current: 1,
          size: 50,
        })
      }
      if (url.includes('/question-banks/11/questions') && (!init?.method || init.method === 'GET')) {
        return jsonOk({
          records: [
            {
              id: 701,
              title: 'G1 垃圾收集器 Mixed GC 触发条件',
              questionType: 'BASIC',
              difficulty: 'MEDIUM',
              ownerType: 'SYSTEM',
              tagList: ['JVM', 'GC'],
            },
            {
              id: 702,
              title: '如何排查 DirectByteBuffer 堆外内存泄漏',
              questionType: 'EXPERIENCE',
              difficulty: 'HARD',
              ownerType: 'SYSTEM',
              tagList: ['JVM', 'Netty'],
            },
          ],
          total: 2,
          current: 1,
          size: 100,
        })
      }
      if (url.endsWith('/questionBank/add') && init?.method === 'POST') {
        const body = JSON.parse(String(init.body)) as { title: string }
        createdBankTitle = body.title
        return jsonOk(11)
      }
      if (url.endsWith('/admin/question-banks/11/questions') && init?.method === 'POST') {
        const body = JSON.parse(String(init.body)) as { title: string }
        createdQuestionTitle = body.title
        return jsonOk(703)
      }
      if (url.endsWith('/question/delete/batch') && init?.method === 'POST') {
        const body = JSON.parse(String(init.body)) as { questionIdList: number[] }
        batchDeletedIds = body.questionIdList
        return jsonOk(true)
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-admin', { id: 1, userAccount: 'admin', userName: '管理员', userRole: 'ADMIN' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin/questions') // 同时验证 /admin/questions 重定向到 /admin/banks
    await router.isReady()
    expect(router.currentRoute.value.path).toBe('/admin/banks')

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

    expect(wrapper.text()).toContain('JVM 核心调优题库')
    expect(wrapper.text()).toContain('G1 垃圾收集器 Mixed GC 触发条件')

    // 新建官方题库
    await wrapper.get('[data-testid="admin-create-bank-btn"]').trigger('click')
    await wrapper.get('input[name="officialBankTitle"]').setValue('分布式事务专题库')
    await wrapper.get('[data-testid="admin-save-bank-btn"]').trigger('click')
    await flushPromises()
    expect(createdBankTitle).toBe('分布式事务专题库')

    // 新增官方题目
    await wrapper.get('[data-testid="admin-create-question-btn"]').trigger('click')
    await wrapper.get('input[name="officialQuestionTitle"]').setValue('Seata AT 模式二阶段回滚原理')
    await wrapper.get('[data-testid="admin-save-question-btn"]').trigger('click')
    await flushPromises()
    expect(createdQuestionTitle).toBe('Seata AT 模式二阶段回滚原理')

    // 全选并批量删除题目（GlassCheckbox 使用 role="checkbox" 按钮交互）
    const checkboxes = wrapper.findAll('button[role="checkbox"]')
    await checkboxes[0]?.trigger('click')
    await flushPromises()

    await wrapper.get('[data-testid="admin-batch-delete-btn"]').trigger('click')
    await wrapper.get('[data-testid="admin-confirm-batch-delete-btn"]').trigger('click')
    await flushPromises()
    expect(batchDeletedIds).toEqual([701, 702])

    wrapper.unmount()
  })

  it('用户管理台支持分页展示头像、限制 pageSize<=20、新增用户、禁止自删并支持滑动确认删除其他用户', async () => {
    let queriedPageSize = 0
    let createdAccount = ''
    let deletedUserId = 0

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.endsWith('/user/list/page/vo') && init?.method === 'POST') {
        const body = JSON.parse(String(init.body)) as { pageSize: number }
        queriedPageSize = body.pageSize
        return jsonOk({
          records: [
            {
              id: 1,
              userAccount: 'admin',
              userName: '当前管理员',
              userAvatar: 'https://cdn.example.com/admin.png',
              userRole: 'ADMIN',
              status: 'ENABLED',
              createTime: '2026-11-01T10:00:00',
            },
            {
              id: 82,
              userAccount: 'stu_zhang',
              userName: '张同学',
              userRole: 'USER',
              status: 'ENABLED',
              memberExpireAt: '2027-02-01T00:00:00',
              createTime: '2026-12-20T12:00:00',
            },
          ],
          total: 2,
          current: 1,
          size: 10,
        })
      }
      if (url.endsWith('/user/add') && init?.method === 'POST') {
        const body = JSON.parse(String(init.body)) as { userAccount: string }
        createdAccount = body.userAccount
        return jsonOk(83)
      }
      if (url.endsWith('/user/delete') && init?.method === 'POST') {
        const body = JSON.parse(String(init.body)) as { id: number }
        deletedUserId = body.id
        return jsonOk(true)
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-admin', { id: 1, userAccount: 'admin', userName: '当前管理员', userRole: 'ADMIN' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin/users')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassDialog: GlassDialogStub,
          GlassSlideToConfirm: GlassSlideToConfirmStub,
        },
      },
    })
    await flushPromises()

    expect(queriedPageSize).toBeLessThanOrEqual(20)
    expect(wrapper.find('[data-testid="admin-user-avatar-img"]').attributes('src')).toBe(
      'https://cdn.example.com/admin.png',
    )
    // 当前管理员本人的删除按钮必须处于禁用保护状态
    expect(wrapper.get('[data-testid="admin-delete-user-1"]').attributes('disabled')).toBeDefined()

    // 新增用户
    await wrapper.get('[data-testid="admin-open-create-user-btn"]').trigger('click')
    await wrapper.get('input[name="adminCreateAccount"]').setValue('candidate_new')
    await wrapper.get('input[name="adminUserName"]').setValue('新候选人')
    await wrapper.get('[data-testid="admin-save-user-btn"]').trigger('click')
    await flushPromises()
    expect(createdAccount).toBe('candidate_new')

    // 滑动确认删除用户 #82
    await wrapper.get('[data-testid="admin-delete-user-82"]').trigger('click')
    await flushPromises()
    await wrapper.get('[data-testid="slide-confirm-trigger"]').trigger('click')
    await flushPromises()
    expect(deletedUserId).toBe(82)

    wrapper.unmount()
  })

  it('操作审计日志支持多维筛选、展开日期滚轮、打开详情抽屉查看完整端点与复制 TraceId', async () => {
    let lastAuditQuery: Record<string, unknown> = {}
    const writeTextSpy = vi.fn().mockResolvedValue(undefined)
    Object.defineProperty(navigator, 'clipboard', {
      configurable: true,
      value: { writeText: writeTextSpy },
    })

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.endsWith('/admin/operation-logs/list') && init?.method === 'POST') {
        lastAuditQuery = JSON.parse(String(init.body)) as Record<string, unknown>
        return jsonOk({
          records: [
            {
              id: 5001,
              adminId: 1,
              adminAccount: 'admin',
              action: 'IMPORT',
              resourceType: 'QUESTION_BANK',
              resourceId: '11',
              description: '导入微服务面试题 PDF',
              requestMethod: 'POST',
              requestPath: '/api/v1/question-banks/11/imports',
              resultStatus: 'FAILED',
              errorMessage: 'PDF 页数超出单次上限',
              durationMs: 186,
              ipAddress: '127.0.0.1',
              userAgent: 'Mozilla/5.0',
              traceId: 'trace-9f8e7d6c5b4a',
              createdAt: '2026-12-28T20:10:00',
            },
          ],
          total: 1,
          current: 1,
          size: 15,
        })
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-admin', { id: 1, userAccount: 'admin', userName: '管理员', userRole: 'ADMIN' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin/audit-logs')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassSheet: GlassSheetStub,
        },
      },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="audit-total-count"]').text()).toContain('1')

    // 展开日期滚轮并按关键词检索
    await wrapper.get('[data-testid="audit-toggle-date-btn"]').trigger('click')
    expect(wrapper.find('[data-testid="audit-date-reel-panel"]').exists()).toBe(true)

    await wrapper.get('input[name="auditKeyword"]').setValue('trace-9f8e')
    await wrapper.get('[data-testid="audit-search-btn"]').trigger('click')
    await flushPromises()
    expect(lastAuditQuery.keyword).toBe('trace-9f8e')

    // 打开单条审计详情抽屉并复制 TraceId
    await wrapper.get('[data-testid="open-audit-detail-5001"]').trigger('click')
    await flushPromises()

    const sheetBody = wrapper.get('[data-testid="audit-detail-sheet-body"]')
    expect(sheetBody.text()).toContain('/api/v1/question-banks/11/imports')
    expect(sheetBody.text()).toContain('PDF 页数超出单次上限')

    await wrapper.get('[data-testid="sheet-copy-trace-btn"]').trigger('click')
    await flushPromises()
    expect(writeTextSpy).toHaveBeenCalledWith('trace-9f8e7d6c5b4a')

    wrapper.unmount()
  })
})
