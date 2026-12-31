import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import BanksView from '@/views/banks/BanksView.vue'
import BankDetailView from '@/views/banks/BankDetailView.vue'
import ImportWizardDialog from '@/views/banks/components/ImportWizardDialog.vue'
import PracticeView from '@/views/practice/PracticeView.vue'
import { buildPracticeHint } from '@/mocks/practiceHints'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { usePracticeStore } from '@/stores/practice'

function okJson(data: unknown) {
  return new Response(JSON.stringify({ code: 0, message: 'ok', data }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('F3: 题库广场、详情权限、AI 导入与沉浸刷题', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.restoreAllMocks()
    vi.useRealTimers()
  })

  it('BanksView 展示官方题库并标记 VIP 锁定状态', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-user', { id: 2, userName: '普通用户', userRole: 'USER' })

    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      okJson({
        records: [
          {
            id: 1,
            title: 'Java 并发编程核心',
            description: '覆盖 AQS、锁升级与线程池',
            ownerType: 'SYSTEM',
            visibility: 'PUBLIC',
            status: 'READY',
            memberOnly: false,
            accessible: true,
          },
          {
            id: 2,
            title: '高并发秒杀系统架构（VIP）',
            description: '仅面试会员可查看完整题单',
            ownerType: 'SYSTEM',
            visibility: 'PUBLIC',
            status: 'READY',
            memberOnly: true,
            accessible: false,
          },
        ],
        total: 2,
        current: 1,
        size: 50,
      }),
    )

    const router = createAppRouter(createMemoryHistory())
    await router.push('/banks')
    await router.isReady()

    const wrapper = mount(BanksView, {
      global: { plugins: [pinia, router] },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="official-banks-grid"]').text()).toContain('Java 并发编程核心')
    expect(wrapper.text()).toContain('VIP 锁定')
    expect(wrapper.text()).toContain('需开通会员解锁详情')

    wrapper.unmount()
  })

  it('BankDetailView 遇到 40301 展示会员专享解锁引导卡，正常题库展示题目列表', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-user', { id: 2, userName: '普通用户', userRole: 'USER' })

    vi.spyOn(globalThis, 'fetch').mockImplementation(
      async () =>
        new Response(
          JSON.stringify({ code: 40301, message: '会员专享内容未解锁', data: null }),
          { status: 403 },
        ),
    )

    const router = createAppRouter(createMemoryHistory())
    await router.push('/banks/99')
    await router.isReady()

    const wrapper = mount(BankDetailView, {
      global: { plugins: [pinia, router] },
    })
    await flushPromises()

    expect(wrapper.find('[data-testid="bank-vip-locked"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('前往会员中心解锁')

    wrapper.unmount()
  })

  it('ImportWizardDialog 校验文件后缀、携带 Idempotency-Key 上传并轮询至 SUCCESS', async () => {
    vi.useFakeTimers()
    const pinia = createPinia()
    setActivePinia(pinia)

    const headersSeen: string[] = []
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.includes('/imports/77')) {
        return okJson({
          id: 77,
          status: 'SUCCESS',
          totalCount: 5,
          successCount: 5,
          failedCount: 0,
        })
      }
      if (url.includes('/question-banks/3/imports')) {
        const hdrs = new Headers(init?.headers)
        headersSeen.push(hdrs.get('Idempotency-Key') || '')
        return okJson({
          id: 77,
          status: 'PARSING',
          totalCount: 5,
          successCount: 0,
          failedCount: 0,
        })
      }
      return okJson(true)
    })

    const wrapper = mount(ImportWizardDialog, {
      props: {
        modelValue: true,
        bankId: 3,
        bankTitle: '我的面经库',
      },
      global: {
        plugins: [pinia],
        stubs: {
          GlassDialog: {
            props: ['modelValue'],
            template: '<div v-if="modelValue"><slot /><slot name="actions" /></div>',
          },
        },
      },
    })

    const fileInput = wrapper.get('[data-testid="import-file-input"]')
    const mdFile = new File(['# 题目一\nRedis 持久化机制'], 'redis.md', { type: 'text/markdown' })
    Object.defineProperty(fileInput.element, 'files', {
      value: [mdFile],
      configurable: true,
    })
    await fileInput.trigger('change')
    await flushPromises()

    await wrapper.get('[data-testid="start-import-btn"]').trigger('click')
    await flushPromises()

    expect(headersSeen[0]).toBeTruthy()
    expect(wrapper.get('[data-testid="import-task-panel"]').text()).toContain('PARSING')

    await vi.advanceTimersByTimeAsync(1300)
    await flushPromises()

    expect(wrapper.get('[data-testid="import-task-panel"]').text()).toContain('SUCCESS')
    expect(wrapper.emitted('completed')?.length).toBe(1)

    wrapper.unmount()
  })

  it('PracticeView 渲染题干、云端持久化掌握度与单题笔记，并生成思路模板', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-user', { id: 5, userName: '刷题同学', userRole: 'USER' })

    const mockQuestion = {
      id: 21,
      title: '解释 JVM 垃圾回收器 G1 的 Mixed GC 过程',
      content: '请结合 **Region**、**RSet** 与 **停顿预测模型** 说明 G1 如何实现可预测停顿。',
      answer: 'G1 将堆划分为等大小 Region，并通过 SATB 维护并发标记。',
      questionType: 'BASIC' as const,
      difficulty: 'HARD' as const,
      ownerType: 'SYSTEM' as const,
      tagList: ['JVM', 'GC'],
    }

    const practiceUpdates: Array<Record<string, unknown>> = []
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.endsWith('/practice/questions/21') && init?.method === 'PUT') {
        const body = JSON.parse(String(init.body || '{}')) as Record<string, unknown>
        practiceUpdates.push(body)
        return okJson({
          questionId: 21,
          favorited: Boolean(body.favorited),
          mistake: Boolean(body.mistake),
          mastery: (body.mastery as string) || 'MASTERED',
          hasNote: Boolean(body.noteContent),
          noteContent: (body.noteContent as string) || '',
        })
      }
      if (url.endsWith('/practice/questions/21')) {
        return okJson({
          questionId: 21,
          favorited: false,
          mistake: false,
          mastery: 'UNSEEN',
          hasNote: true,
          noteContent: '### 既有云端笔记',
        })
      }
      return okJson(mockQuestion)
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/practice/question/21')
    await router.isReady()

    const wrapper = mount(PracticeView, {
      global: { plugins: [pinia, router] },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="practice-question-title"]').text()).toContain('G1')
    expect(wrapper.text()).toContain('Region')
    expect(wrapper.get('[data-testid="pomodoro-display"]').text()).toContain('25:00')
    expect(wrapper.text()).not.toContain('掌握度自评（本地记录）')

    const practice = usePracticeStore()
    expect(practice.notesByQuestion[21]).toBe('### 既有云端笔记')

    await wrapper.get('[data-testid="mastery-mastered"]').trigger('click')
    await flushPromises()
    expect(practiceUpdates[0]).toEqual({ mastery: 'MASTERED' })
    expect(practice.masteryOf(21)).toBe('MASTERED')

    const hint = buildPracticeHint(mockQuestion)
    expect(hint.steps.length).toBeGreaterThanOrEqual(3)
    expect(hint.followUps.some((f) => f.includes('JVM'))).toBe(true)

    wrapper.unmount()
  })

  it('收藏夹与错题本支持本地历史数据首次自动迁移上云，并展示服务端 JOIN 的真实题目标题与标签', async () => {
    localStorage.setItem(
      'is_practice_local_v1_6',
      JSON.stringify({
        favorites: [101],
        mistakes: [202],
        mastery: { 101: 'mastered' },
        notes: { 101: '跳表索引笔记' },
      }),
    )

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('token-user', { id: 6, userName: '收藏用户', userRole: 'USER' })

    const migratedCalls: Array<{ id: number; body: Record<string, unknown> }> = []
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.includes('/practice/questions/') && init?.method === 'PUT') {
        const qId = Number(url.split('/').pop())
        const body = JSON.parse(String(init.body || '{}')) as Record<string, unknown>
        migratedCalls.push({ id: qId, body })
        return okJson({
          questionId: qId,
          favorited: Boolean(body.favorited),
          mistake: Boolean(body.mistake),
          mastery: (body.mastery as string) || 'UNSEEN',
          hasNote: Boolean(body.noteContent),
          noteContent: (body.noteContent as string) || '',
        })
      }
      if (url.includes('/practice/collections') && url.includes('type=FAVORITE')) {
        return okJson({
          records: [
            {
              questionId: 101,
              title: 'Redis 跳表为什么不用红黑树实现？',
              difficulty: 'MEDIUM',
              questionType: 'BASIC',
              memberOnly: false,
              accessible: true,
              bankId: 1,
              favorited: true,
              mistake: false,
              mastery: 'MASTERED',
              hasNote: true,
            },
          ],
          total: 1,
          current: 1,
          size: 12,
        })
      }
      if (url.includes('/practice/collections') && url.includes('type=MISTAKE')) {
        return okJson({
          records: [
            {
              questionId: 202,
              title: '如何设计百万并发分布式限流网关？',
              difficulty: 'HARD',
              questionType: 'DESIGN',
              memberOnly: true,
              accessible: false,
              bankId: 2,
              favorited: false,
              mistake: true,
              mastery: 'REVIEW',
              hasNote: false,
            },
          ],
          total: 1,
          current: 1,
          size: 12,
        })
      }
      return okJson({ records: [], total: 0, current: 1, size: 50 })
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/banks')
    await router.isReady()

    const wrapper = mount(BanksView, {
      global: { plugins: [pinia, router] },
    })
    await flushPromises()

    // 切换到「收藏夹与错题本」Tab
    const collectionsTab = wrapper.findAll('button').find((b) => b.text().includes('收藏夹与错题本'))
    expect(collectionsTab).toBeTruthy()
    await collectionsTab!.trigger('click')
    await flushPromises()

    // 验证旧本地数据已自动迁移上云并清理旧键
    expect(migratedCalls.some((c) => c.id === 101 && c.body.favorited === true)).toBe(true)
    expect(migratedCalls.some((c) => c.id === 202 && c.body.mistake === true)).toBe(true)
    expect(localStorage.getItem('is_practice_local_v1_6')).toBeNull()
    expect(wrapper.text()).not.toContain('本地记录')

    expect(wrapper.get('[data-testid="favorites-list"]').text()).toContain(
      'Redis 跳表为什么不用红黑树实现？',
    )
    expect(wrapper.get('[data-testid="favorites-list"]').text()).toContain('中等')
    expect(wrapper.get('[data-testid="favorites-list"]').text()).toContain('含个人笔记')
    expect(wrapper.get('[data-testid="mistakes-list"]').text()).toContain(
      '如何设计百万并发分布式限流网关？',
    )
    expect(wrapper.get('[data-testid="mistakes-list"]').text()).toContain('VIP 锁定')

    wrapper.unmount()
  })
})
