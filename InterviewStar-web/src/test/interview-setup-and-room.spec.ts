import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { useSpeechInput } from '@/composables/useSpeechInput'
import { sweepAdapter } from '@/composables/useSweepNavigation'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { useInterviewStore } from '@/stores/interview'

class MockWebSocket {
  static instances: MockWebSocket[] = []

  readonly url: string
  readyState = 0
  sent: string[] = []
  onopen: (() => void) | null = null
  onmessage: ((event: { data: string }) => void) | null = null
  onerror: (() => void) | null = null
  onclose: (() => void) | null = null

  constructor(url: string) {
    this.url = url
    MockWebSocket.instances.push(url ? this : this)
  }

  open() {
    this.readyState = 1
    this.onopen?.()
  }

  send(payload: string) {
    this.sent.push(payload)
  }

  serverPush(payload: Record<string, unknown>) {
    this.onmessage?.({ data: JSON.stringify(payload) })
  }

  close() {
    this.readyState = 3
    this.onclose?.()
  }
}

function jsonOk(data: unknown) {
  return new Response(JSON.stringify({ code: 0, message: 'ok', data }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('F4: AI 面试筹备舱、WebSocket 实时面试状态机与语音输入', () => {
  const originalWebSocket = globalThis.WebSocket

  beforeEach(() => {
    MockWebSocket.instances = []
    ;(globalThis as unknown as { WebSocket: unknown }).WebSocket = MockWebSocket
    setActivePinia(createPinia())
  })

  afterEach(() => {
    ;(globalThis as unknown as { WebSocket: unknown }).WebSocket = originalWebSocket
    vi.restoreAllMocks()
  })

  it('筹备页加载题库与额度、过滤未解锁 VIP 题库、套用 E4 模板并创建面试扫幕进舱', async () => {
    const sweepSpy = vi.spyOn(sweepAdapter, 'run').mockImplementation((options) => {
      void options.change()
      return true
    })

    let capturedCreateBody = null as { selectedBankIds?: number[]; jd?: string; resume?: string } | null
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.includes('/question-banks?scope=OFFICIAL')) {
        return jsonOk({
          records: [
            {
              id: 101,
              title: 'Java 高并发核心题库',
              ownerType: 'SYSTEM',
              visibility: 'PUBLIC',
              status: 'READY',
              accessible: true,
            },
            {
              id: 102,
              title: '大厂架构 VIP 专享题库',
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
        })
      }
      if (url.includes('/question-banks?scope=MINE')) {
        return jsonOk({
          records: [
            {
              id: 201,
              title: '我的春招项目复盘库',
              ownerType: 'USER',
              visibility: 'PRIVATE',
              status: 'READY',
              accessible: true,
            },
          ],
          total: 1,
          current: 1,
          size: 50,
        })
      }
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
          planName: '月度会员',
          priceFen: 1990,
          durationDays: 30,
          mockPaymentEnabled: true,
        })
      }
      if (url.endsWith('/interviews') && init?.method === 'POST') {
        capturedCreateBody = JSON.parse(String(init.body)) as Record<string, unknown>
        return jsonOk(88)
      }
      if (url.endsWith('/interviews/88')) {
        return jsonOk({
          id: 88,
          status: 'INIT',
          position: 'Java 后端开发工程师',
          createdAt: '2026-12-27T20:00:00',
        })
      }
      if (url.endsWith('/interviews/88/questions')) {
        return jsonOk([])
      }
      if (url.endsWith('/interviews/88/ws-ticket')) {
        return jsonOk('ticket-once-88')
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-secret-should-not-leak', {
      id: 9,
      userName: '求职候选人',
      userRole: 'USER',
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews/new')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassSheet: { template: '<div><slot /></div>' },
        },
      },
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="setup-quota-card"]').text()).toContain('剩余 1 / 1 次')
    expect(wrapper.get('[data-testid="setup-bank-item-102"]').text()).toContain('VIP 专享')

    // 点击 E4 Java 模板一键填入 JD 与简历
    await wrapper.get('[data-testid="preset-java-backend"]').trigger('click')
    await flushPromises()

    const jdArea = wrapper.get('[data-testid="setup-jd-input"]').element as HTMLTextAreaElement
    expect(jdArea.value).toContain('Java 后端开发工程师')

    // 点击全选可用题库：应只包含 101 与 201，绝不包含被锁定的 102
    const selectAllBtn = wrapper
      .findAll('button')
      .find((b) => b.text().includes('全选可用'))
    await selectAllBtn?.trigger('click')
    await flushPromises()

    await wrapper.get('[data-testid="create-interview-submit"]').trigger('click')
    await flushPromises()

    expect(capturedCreateBody).not.toBeNull()
    expect(capturedCreateBody?.selectedBankIds).toEqual([101, 201])
    expect(sweepSpy).toHaveBeenCalledTimes(1)
    expect(router.currentRoute.value.path).toBe('/interviews/88')

    wrapper.unmount()
  })

  it('当返回 42901 月度面试额度用尽时展示升级会员引导卡并支持跳转 /membership', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.includes('/question-banks')) {
        return jsonOk({ records: [], total: 0, current: 1, size: 50 })
      }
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
          planName: '月度会员',
          priceFen: 1990,
          durationDays: 30,
          mockPaymentEnabled: true,
        })
      }
      if (url.endsWith('/interviews') && init?.method === 'POST') {
        return new Response(
          JSON.stringify({
            code: 42901,
            message: '本月 AI 面试额度已用完',
            data: null,
          }),
          { status: 429, headers: { 'Content-Type': 'application/json' } },
        )
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-u2', { id: 10, userName: '普通用户', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews/new')
    await router.isReady()

    const wrapper = mount(App, {
      global: { plugins: [pinia, router], stubs: { GlassToaster: true } },
    })
    await flushPromises()

    await wrapper.get('[data-testid="setup-jd-input"]').setValue('后端工程师岗位职责')
    await wrapper.get('[data-testid="setup-resume-input"]').setValue('熟悉 Spring Cloud 与 MySQL')
    await wrapper.get('[data-testid="create-interview-submit"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="quota-exhausted-banner"]').exists()).toBe(true)
    expect(wrapper.get('[data-testid="quota-exhausted-banner"]').text()).toContain('42901')

    await wrapper.get('[data-testid="quota-go-membership-btn"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/membership')

    wrapper.unmount()
  })

  it('面试舱通过一次性票据建连（URL 不含 JWT），完整驱动阶段、RAG 降级、答题、真实评分、评分失败零伪造与完成归档', async () => {
    let ticketSeq = 0
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.endsWith('/interviews/66')) {
        return jsonOk({
          id: 66,
          status: 'INIT',
          position: 'AI 应用开发工程师',
          createdAt: '2026-12-27T20:10:00',
        })
      }
      if (url.endsWith('/interviews/66/questions')) {
        return jsonOk([])
      }
      if (url.endsWith('/interviews/66/ws-ticket')) {
        ticketSeq += 1
        return jsonOk(`once-ticket-${ticketSeq}`)
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('SUPER_SECRET_JWT_TOKEN', {
      id: 12,
      userName: '候选人小李',
      userRole: 'USER',
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews/66')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassSheet: { template: '<div><slot /></div>' },
        },
      },
    })
    await flushPromises()

    expect(MockWebSocket.instances).toHaveLength(1)
    const ws = MockWebSocket.instances[0]!
    expect(ws.url).toContain('/ws/interview?ticket=once-ticket-1')
    expect(ws.url).not.toContain('SUPER_SECRET_JWT_TOKEN')

    // 打开连接：因状态为 INIT，应自动发送 start_interview
    ws.open()
    expect(ws.sent).toHaveLength(1)
    expect(JSON.parse(ws.sent[0]!)).toEqual({
      type: 'start_interview',
      interviewId: 66,
    })

    // 推送阶段变化、RAG 降级与分批组题进度
    ws.serverPush({
      type: 'stage_change',
      interviewId: 66,
      stage: 'rag_degraded',
      message: '题库检索不可用，已降级为 LLM 出题',
    })
    ws.serverPush({
      type: 'stage_change',
      interviewId: 66,
      stage: 'question_assemble',
      message: '正在按方向生成题目',
      current: 2,
      total: 5,
    })
    await flushPromises()

    expect(wrapper.find('[data-testid="rag-degraded-banner"]').exists()).toBe(true)
    expect(wrapper.get('[data-testid="stage-progress-card"]').text()).toContain('已完成 2/5')

    // 推送第一题并提交回答
    ws.serverPush({
      type: 'question',
      interviewId: 66,
      question_num: 1,
      total: 3,
      content: '请结合项目说明 **Milvus + BM25** 双路召回为什么需要 RRF 融合？',
    })
    await flushPromises()

    expect(wrapper.get('[data-testid="current-question-card"]').text()).toContain('Milvus + BM25')

    await wrapper
      .get('[data-testid="interview-answer-input"]')
      .setValue('向量检索擅长语义泛化，BM25 擅长精确专有名词匹配，RRF 无需归一化异构分值即可稳健融合。')
    await wrapper.get('[data-testid="submit-answer-btn"]').trigger('click')
    await flushPromises()

    expect(ws.sent).toHaveLength(2)
    expect(JSON.parse(ws.sent[1]!)).toEqual({
      type: 'answer',
      interviewId: 66,
      content: '向量检索擅长语义泛化，BM25 擅长精确专有名词匹配，RRF 无需归一化异构分值即可稳健融合。',
    })

    // 推送真实评分
    ws.serverPush({
      type: 'score',
      interviewId: 66,
      score: 88,
      feedback: '准确阐述了语义与词法互补性及 RRF 排序融合优势。',
      key_points_hit: ['语义与精确词法互补', '异构分值免归一化'],
      key_points_missed: ['Rerank 重排开销权衡'],
    })
    await flushPromises()

    const store = useInterviewStore()
    expect(store.scores).toHaveLength(1)
    expect(store.averageScore).toBe(88)
    expect(wrapper.get('[data-testid="latest-score-pill"]').text()).toContain('88 分')

    // 推送第二题及评分失败事件（验证绝不填充默认 50 分）
    ws.serverPush({
      type: 'question',
      interviewId: 66,
      question_num: 2,
      total: 3,
      content: '如何设计 WebSocket 一次性票据防重放？',
    })
    await flushPromises()
    await wrapper.get('[data-testid="interview-answer-input"]').setValue('使用 Redis GETDEL 原子消费。')
    await wrapper.get('[data-testid="submit-answer-btn"]').trigger('click')

    ws.serverPush({
      type: 'stage_change',
      interviewId: 66,
      stage: 'score_failed',
      message: '本题评分失败，已记录且不使用默认分数',
    })
    await flushPromises()

    expect(wrapper.find('[data-testid="score-failed-banner"]').exists()).toBe(true)
    expect(store.scores).toHaveLength(2)
    expect(store.scores[1]?.score).toBeNull()
    expect(store.averageScore).toBe(88)

    // 推送报告与完成事件
    ws.serverPush({
      type: 'report',
      interviewId: 66,
      content: '### 总体评价\n候选人 RAG 工程实践扎实。',
    })
    ws.serverPush({
      type: 'interview_complete',
      interviewId: 66,
    })
    await flushPromises()

    expect(wrapper.find('[data-testid="interview-complete-card"]').exists()).toBe(true)
    await wrapper.get('[data-testid="go-report-btn"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/interviews/66/report')

    wrapper.unmount()
  })

  it('断线后展示 10 分钟重连横幅，手动重连重新申请一次性票据且不重复发送 start_interview', async () => {
    let ticketCount = 0
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.endsWith('/interviews/77')) {
        return jsonOk({
          id: 77,
          status: 'INIT',
          position: 'Java 后端工程师',
          createdAt: '2026-12-27T20:30:00',
        })
      }
      if (url.endsWith('/interviews/77/questions')) {
        return jsonOk([])
      }
      if (url.endsWith('/interviews/77/ws-ticket')) {
        ticketCount += 1
        return jsonOk(`reconnect-ticket-${ticketCount}`)
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-u3', { id: 15, userName: '候选人小王', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews/77')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassSheet: { template: '<div><slot /></div>' },
        },
      },
    })
    await flushPromises()

    const ws1 = MockWebSocket.instances[0]!
    ws1.open()
    expect(ws1.sent).toHaveLength(1) // start_interview

    ws1.serverPush({
      type: 'question',
      interviewId: 77,
      question_num: 1,
      content: '请谈谈线程池拒绝策略的选型。',
    })
    await flushPromises()

    // 模拟意外断线
    ws1.close()
    await flushPromises()

    expect(wrapper.find('[data-testid="ws-reconnect-banner"]').exists()).toBe(true)

    // 点击立即重连：应签发第 2 张新一次性票据，连接建立后不再发送 start_interview
    await wrapper.get('[data-testid="manual-reconnect-btn"]').trigger('click')
    await flushPromises()

    expect(ticketCount).toBe(2)
    expect(MockWebSocket.instances).toHaveLength(2)
    const ws2 = MockWebSocket.instances[1]!
    expect(ws2.url).toContain('ticket=reconnect-ticket-2')

    ws2.open()
    await flushPromises()
    expect(ws2.sent).toHaveLength(0)
    expect(wrapper.find('[data-testid="ws-reconnect-banner"]').exists()).toBe(false)

    wrapper.unmount()
  })

  it('异常结束会话（FAILED）不伪造绿灯完成态、不渲染挤压胶囊或空白重复卡片，且无评分时不误导跳转空报告', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.endsWith('/interviews/99')) {
        return jsonOk({
          id: 99,
          status: 'FAILED',
          position: 'Java 后端开发工程师',
          errorCode: 'LLM_UPSTREAM_ERROR',
          createdAt: '2026-12-27T21:00:00',
          finishedAt: '2026-12-27T21:00:05',
        })
      }
      if (url.endsWith('/interviews/99/questions')) {
        return jsonOk([])
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-u4', { id: 18, userName: '候选人小陈', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews/99')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassSheet: { template: '<div><slot /></div>' },
        },
      },
    })
    await flushPromises()

    // 严禁给 GlassThinkingOrbs 传 label 导致渲染出 .glass-thinking-pill 挤压溢出
    expect(wrapper.find('.glass-thinking-pill').exists()).toBe(false)
    // 不得误报“本场模拟面试已完成”
    expect(wrapper.text()).not.toContain('本场模拟面试已完成')
    // 结束态合并为单一结算面板，不再重复出现顶部红色横幅或无有效评分的报告跳转按钮
    expect(wrapper.find('[data-testid="ws-error-banner"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="interview-complete-card"]').exists()).toBe(true)
    expect(wrapper.get('[data-testid="interview-complete-card"]').text()).toContain('流程异常闭合')
    expect(wrapper.find('[data-testid="go-report-btn"]').exists()).toBe(false)

    wrapper.unmount()
  })

  it('筹备页支持切换「URL 解析岗位」模式并将公网招聘链接提交至后端解析', async () => {
    vi.spyOn(sweepAdapter, 'run').mockImplementation((options) => {
      void options.change()
      return true
    })

    let submittedJd = ''
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = String(input)
      if (url.includes('/question-banks')) {
        return jsonOk({ records: [], total: 0, current: 1, size: 50 })
      }
      if (url.endsWith('/membership/me')) {
        return jsonOk({
          memberActive: true,
          usageMonth: '2026-12',
          monthlyInterviewUsed: 0,
          monthlyInterviewLimit: 3,
          monthlyInterviewRemaining: 3,
          memberMonthlyInterviews: 3,
          unlimited: false,
          planCode: 'monthly',
          planName: '月度会员',
          priceFen: 1990,
          durationDays: 30,
          mockPaymentEnabled: true,
        })
      }
      if (url.endsWith('/interviews') && init?.method === 'POST') {
        const body = JSON.parse(String(init.body)) as { jd: string }
        submittedJd = body.jd
        return jsonOk(105)
      }
      if (url.endsWith('/interviews/105')) {
        return jsonOk({ id: 105, status: 'INIT', createdAt: '2026-12-27T22:00:00' })
      }
      if (url.endsWith('/interviews/105/questions')) {
        return jsonOk([])
      }
      if (url.endsWith('/interviews/105/ws-ticket')) {
        return jsonOk('ticket-105')
      }
      return jsonOk({})
    })

    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.setAuth('jwt-url-user', { id: 21, userName: '候选人', userRole: 'USER' })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/interviews/new')
    await router.isReady()

    const wrapper = mount(App, {
      global: {
        plugins: [pinia, router],
        stubs: {
          GlassToaster: true,
          GlassSheet: { template: '<div><slot /></div>' },
        },
      },
    })
    await flushPromises()

    await wrapper.get('[data-testid="jd-mode-url-btn"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="jd-url-panel"]').exists()).toBe(true)
    await wrapper.get('input[name="jdUrl"]').setValue('https://careers.example.com/jobs/backend-2027')
    await wrapper.get('[data-testid="setup-resume-input"]').setValue('3 年 Java 微服务与高并发系统研发经验')
    await wrapper.get('[data-testid="create-interview-submit"]').trigger('click')
    await flushPromises()

    expect(submittedJd).toBe('https://careers.example.com/jobs/backend-2027')
    expect(router.currentRoute.value.path).toBe('/interviews/105')

    wrapper.unmount()
  })

  it('E5 语音输入在无 Web Speech API 环境自动降级，支持时可正常回填识别文本', () => {
    const collected: string[] = []
    const unsupported = useSpeechInput((txt) => collected.push(txt))
    expect(unsupported.isSupported.value).toBe(false)

    class FakeSpeechRecognition {
      lang = ''
      continuous = false
      interimResults = false
      onresult: ((e: unknown) => void) | null = null
      onerror: ((e: { error?: string }) => void) | null = null
      onend: (() => void) | null = null
      start() {
        this.onresult?.({
          resultIndex: 0,
          results: {
            length: 1,
            0: {
              isFinal: true,
              length: 1,
              0: { transcript: '使用 Redisson 看门狗机制续期分布式锁' },
            },
          },
        })
      }
      stop() {
        this.onend?.()
      }
    }

    ;(window as unknown as { webkitSpeechRecognition?: unknown }).webkitSpeechRecognition =
      FakeSpeechRecognition

    const supported = useSpeechInput((txt) => collected.push(txt))
    expect(supported.isSupported.value).toBe(true)
    supported.start()
    expect(collected).toEqual(['使用 Redisson 看门狗机制续期分布式锁'])
    supported.stop()
    expect(supported.isListening.value).toBe(false)

    delete (window as unknown as { webkitSpeechRecognition?: unknown }).webkitSpeechRecognition
  })
})
