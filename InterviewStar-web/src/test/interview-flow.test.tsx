import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { InterviewRoom } from '../features/interview/InterviewRoom'
import { ReportPage } from '../features/report/ReportPage'
import { issueInterviewTicket } from '../api/interviews'
import { deleteInterview, getInterviewReport } from '../api/reports'

vi.mock('../api/interviews', () => ({
  createInterview: vi.fn(),
  getInterview: vi.fn(),
  getInterviewQuestions: vi.fn(),
  issueInterviewTicket: vi.fn(),
}))

vi.mock('../api/reports', () => ({
  getInterviewReport: vi.fn(),
  deleteInterview: vi.fn(),
}))

class FakeWebSocket {
  static instances: FakeWebSocket[] = []
  static OPEN = 1
  readyState = 0
  url: string
  onopen: (() => void) | null = null
  onmessage: ((event: { data: string }) => void) | null = null
  onclose: (() => void) | null = null
  onerror: (() => void) | null = null
  sent: string[] = []

  constructor(url: string) {
    this.url = url
    FakeWebSocket.instances.push(this)
  }

  send(data: string) { this.sent.push(data) }
  close() { this.readyState = 3 }
  open() {
    this.readyState = 1
    this.onopen?.()
  }
  receive(message: Record<string, unknown>) {
    this.onmessage?.({ data: JSON.stringify(message) })
  }
  disconnect() {
    this.readyState = 3
    this.onclose?.()
  }
}

function renderInterview() {
  return render(
    <MemoryRouter initialEntries={['/interviews/11']}>
      <Routes>
        <Route path="/interviews/:id" element={<InterviewRoom />} />
        <Route path="/interviews/:id/report" element={<ReportPage />} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('AI 面试完整交互', () => {
  beforeEach(() => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    FakeWebSocket.instances = []
    vi.stubGlobal('WebSocket', FakeWebSocket)
    vi.mocked(issueInterviewTicket).mockResolvedValue('one-time-ticket')
    vi.mocked(getInterviewReport).mockResolvedValue({
      interviewId: 11,
      overallScore: 75,
      overallLevel: 'B',
      strengths: ['基础良好'],
      weaknesses: ['并发深度不足'],
      reviewPlan: { study_plan: [{ topic: '并发', objective: '掌握锁机制', actions: ['复习 AQS'] }], resources: [] },
      createdAt: '2026-12-05T10:00:00',
    })
  })

  afterEach(() => {
    cleanup()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
    vi.clearAllMocks()
  })

  it('处理票据连接、答题、评分、降级、报告和当次报告页', async () => {
    renderInterview()
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1))
    const socket = FakeWebSocket.instances[0]
    expect(socket.url).toContain('ticket=one-time-ticket')
    expect(socket.url).not.toContain('Bearer')

    act(() => socket.open())
    await waitFor(() => expect(socket.sent.some((text) => JSON.parse(text).type === 'start_interview')).toBe(true))
    expect(JSON.parse(socket.sent[0]).interviewId).toBe(11)

    act(() => {
      socket.receive({ type: 'stage_change', interviewId: 11, stage: 'interview', message: '面试开始' })
      socket.receive({ type: 'question', interviewId: 11, question_num: 1, content: '请解释 AQS' })
    })
    expect(await screen.findByText('请解释 AQS')).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('你的回答'), { target: { value: 'AQS 使用同步队列' } })
    fireEvent.click(screen.getByRole('button', { name: '提交回答' }))
    const answer = socket.sent.map((text) => JSON.parse(text)).find((message) => message.type === 'answer')
    expect(answer).toMatchObject({ interviewId: 11, content: 'AQS 使用同步队列' })

    act(() => {
      socket.receive({ type: 'score', interviewId: 11, score: 50, feedback: '遗漏独占模式', key_points_hit: [], key_points_missed: ['AQS'] })
      socket.receive({ type: 'stage_change', interviewId: 11, stage: 'rag_degraded', message: '题库检索不可用，已降级为 LLM 出题' })
      socket.receive({ type: 'stage_change', interviewId: 11, stage: 'question_assemble', message: '题目生成进度', current: 10, total: 31 })
      socket.receive({ type: 'report', interviewId: 11, content: '# 评估报告' })
      socket.receive({ type: 'review_plan', interviewId: 11, content: '# 复习计划' })
      socket.receive({ type: 'interview_complete', interviewId: 11 })
    })

    expect(await screen.findByText('已完成 10/31，剩余 21 个方向')).toBeInTheDocument()
    expect(await screen.findByText(/得分：50/)).toBeInTheDocument()
    expect(screen.getAllByText(/已降级为 LLM 出题/).length).toBeGreaterThan(0)
    expect(screen.getByText('评估报告已生成')).toBeInTheDocument()
    expect(screen.getByText('复习计划已生成')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('link', { name: '查看完整报告' }))
    expect(await screen.findByText('整体评分：75')).toBeInTheDocument()
    expect(screen.getByText('并发深度不足')).toBeInTheDocument()
    expect(screen.getByText('掌握锁机制')).toBeInTheDocument()
  })

  it('断线后可使用新票据重连，终止消息携带 interviewId', async () => {
    renderInterview()
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(1))
    const first = FakeWebSocket.instances[0]
    act(() => first.open())
    await waitFor(() => expect(first.sent.length).toBeGreaterThan(0))
    act(() => first.disconnect())

    expect(await screen.findByRole('button', { name: '重新连接' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '重新连接' }))
    await waitFor(() => expect(FakeWebSocket.instances).toHaveLength(2))
    act(() => FakeWebSocket.instances[1].open())

    fireEvent.click(screen.getByRole('button', { name: '终止面试' }))
    const quit = FakeWebSocket.instances[1].sent.map((text) => JSON.parse(text)).find((message) => message.type === 'quit_interview')
    expect(quit).toMatchObject({ interviewId: 11 })
  })

  it('报告页可以删除当前面试并返回题库', async () => {
    vi.mocked(deleteInterview).mockResolvedValue(true)
    render(
      <MemoryRouter initialEntries={['/interviews/11/report']}>
        <Routes><Route path="/interviews/:id/report" element={<ReportPage />} /></Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByText('整体评分：75')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '删除本次面试' }))
    await waitFor(() => expect(deleteInterview).toHaveBeenCalledWith(11))
  })
})
