import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { InterviewHistoryPage } from '../features/interview/InterviewHistoryPage'
import { exportInterviewMarkdown, listInterviewHistory, getInterviewQuestions } from '../api/interviews'
import { deleteInterview, getInterviewReport } from '../api/reports'

vi.mock('../api/interviews', () => ({
  listInterviewHistory: vi.fn(),
  exportInterviewMarkdown: vi.fn(),
  getInterviewQuestions: vi.fn(),
  getInterview: vi.fn(),
}))

vi.mock('../api/reports', () => ({
  getInterviewReport: vi.fn(),
  deleteInterview: vi.fn(),
}))

const today = new Date().toISOString()
const old = new Date(Date.now() - 8 * 24 * 3600 * 1000).toISOString()

const history = [
  { id: 1, position: 'Java 后端工程师', status: 'COMPLETED', overallScore: 82, overallLevel: 'B', questionCount: 2, createdAt: today },
  { id: 2, position: '前端工程师', status: 'TERMINATED', overallScore: 55, overallLevel: 'C', questionCount: 1, createdAt: old },
]

describe('面试历史页', () => {
  beforeEach(() => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    vi.mocked(listInterviewHistory).mockResolvedValue({ records: history, total: 2, current: 1, size: 20 })
    vi.mocked(getInterviewReport).mockResolvedValue({
      interviewId: 1,
      overallScore: 82,
      overallLevel: 'B',
      strengths: ['基础扎实'],
      weaknesses: ['并发深度不足'],
      report: { summary: '整体良好' },
      reviewPlan: { study_plan: [{ topic: '并发', objective: '掌握 AQS', actions: ['复习'] }], resources: [] },
      createdAt: today,
    })
    vi.mocked(getInterviewQuestions).mockResolvedValue([
      { id: 1, questionNo: 1, questionSnapshot: '请解释 AQS', answer: '同步队列', score: 80, scoreStatus: 'SCORED' },
    ])
    vi.mocked(deleteInterview).mockResolvedValue(true)
    vi.mocked(exportInterviewMarkdown).mockResolvedValue(new Blob(['# 报告']))
    vi.stubGlobal('URL', { ...URL, createObjectURL: vi.fn(() => 'blob:report'), revokeObjectURL: vi.fn() })
  })

  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
    vi.clearAllMocks()
  })

  it('按今天、更早分组展示历史，并可查看选中记录的报告与快照', async () => {
    render(<MemoryRouter><InterviewHistoryPage /></MemoryRouter>)

    expect(await screen.findByText('今天')).toBeInTheDocument()
    expect(await screen.findByText('更早')).toBeInTheDocument()
    expect(await screen.findByText('Java 后端工程师')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: /Java 后端工程师/ }))

    expect(await screen.findByText('整体评分：82')).toBeInTheDocument()
    expect(await screen.findByText('请解释 AQS')).toBeInTheDocument()
    expect(await screen.findByText('并发深度不足')).toBeInTheDocument()
  })

  it('筛选会重新请求历史，删除会调用接口', async () => {
    render(<MemoryRouter><InterviewHistoryPage /></MemoryRouter>)
    await screen.findByText('Java 后端工程师')

    fireEvent.change(screen.getByLabelText('岗位筛选'), { target: { value: 'Java' } })
    fireEvent.change(screen.getByLabelText('状态筛选'), { target: { value: 'COMPLETED' } })
    fireEvent.click(screen.getByRole('button', { name: '筛选' }))

    await waitFor(() => expect(listInterviewHistory).toHaveBeenLastCalledWith(
      expect.objectContaining({ position: 'Java', status: 'COMPLETED' }),
    ))

    fireEvent.click(screen.getByRole('button', { name: /Java 后端工程师/ }))
    await screen.findByText('整体评分：82')
    fireEvent.click(screen.getByRole('button', { name: '删除本次面试' }))
    await waitFor(() => expect(deleteInterview).toHaveBeenCalledWith(1))
  })

  it('导出会创建 Markdown 下载链接', async () => {
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined)
    render(<MemoryRouter><InterviewHistoryPage /></MemoryRouter>)
    await screen.findByText('Java 后端工程师')
    fireEvent.click(screen.getByRole('button', { name: /Java 后端工程师/ }))
    await screen.findByText('整体评分：82')

    fireEvent.click(screen.getByRole('button', { name: '导出 Markdown' }))
    await waitFor(() => expect(exportInterviewMarkdown).toHaveBeenCalledWith(1))
    expect(click).toHaveBeenCalled()
  })
})
