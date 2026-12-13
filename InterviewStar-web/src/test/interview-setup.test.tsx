import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { InterviewSetup } from '../features/interview/InterviewSetup'
import { createInterview } from '../api/interviews'
import { listBanks } from '../api/questions'
import { getMembershipStatus } from '../api/membership'

vi.mock('../api/interviews', () => ({ createInterview: vi.fn() }))
vi.mock('../api/questions', () => ({ listBanks: vi.fn() }))
vi.mock('../api/membership', () => ({ getMembershipStatus: vi.fn() }))

describe('面试 JD 与简历输入', () => {
  beforeEach(() => {
    vi.mocked(listBanks).mockResolvedValue({ records: [], total: 0, current: 1, size: 20 })
    vi.mocked(createInterview).mockResolvedValue(11)
    vi.mocked(getMembershipStatus).mockResolvedValue({
      memberActive: false,
      usageMonth: '2026-12-01',
      monthlyInterviewUsed: 0,
      monthlyInterviewLimit: 1,
      monthlyInterviewRemaining: 1,
      memberMonthlyInterviews: 3,
      unlimited: false,
      planCode: 'monthly',
      planName: '面试会员',
      priceFen: 1990,
      durationDays: 30,
      mockPaymentEnabled: true,
    })
  })

  it('保留 PDF/Word 文件输入并以旧 FILE 协议提交', async () => {
    const { container } = render(<MemoryRouter><InterviewSetup /></MemoryRouter>)
    const fileInputs = container.querySelectorAll('input[type="file"]')
    expect(fileInputs).toHaveLength(2)

    const jdFile = new File(['JD 原文'], 'jd.pdf', { type: 'application/pdf' })
    fireEvent.change(fileInputs[0], { target: { files: [jdFile] } })
    expect(await screen.findByText('jd.pdf')).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('个人简历'), { target: { value: '简历文本' } })
    fireEvent.click(screen.getByRole('button', { name: '创建并进入面试' }))

    await waitFor(() => expect(createInterview).toHaveBeenCalled())
    const payload = vi.mocked(createInterview).mock.calls[0][0]
    expect(payload.jd.startsWith('[FILE:jd.pdf]')).toBe(true)
    expect(payload.resume).toBe('简历文本')
  })

  it('本月额度用尽时禁用创建并显示会员入口', async () => {
    vi.mocked(getMembershipStatus).mockResolvedValue({
      memberActive: false,
      usageMonth: '2026-12-01',
      monthlyInterviewUsed: 1,
      monthlyInterviewLimit: 1,
      monthlyInterviewRemaining: 0,
      memberMonthlyInterviews: 3,
      unlimited: false,
      planCode: 'monthly',
      planName: '面试会员',
      priceFen: 1990,
      durationDays: 30,
      mockPaymentEnabled: true,
    })
    render(<MemoryRouter><InterviewSetup /></MemoryRouter>)

    expect(await screen.findByRole('button', { name: '开通会员' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '创建并进入面试' })).toBeDisabled()
  })

  it('会员专享题库未解锁时不可在面试范围中勾选', async () => {
    vi.mocked(listBanks).mockImplementation(async (scope) => ({
      records: scope === 'OFFICIAL'
        ? [{
            id: 21,
            title: 'Java 会员题库',
            status: 'READY',
            visibility: 'PUBLIC',
            ownerType: 'SYSTEM',
            memberOnly: true,
            accessible: false,
          }]
        : [],
      total: scope === 'OFFICIAL' ? 1 : 0,
      current: 1,
      size: 20,
    }))
    render(<MemoryRouter><InterviewSetup /></MemoryRouter>)

    const lockedBank = await screen.findByText('Java 会员题库')
    expect(lockedBank.closest('label')).toHaveTextContent('会员专享')
    expect(lockedBank.closest('label')?.querySelector('input')).toBeDisabled()
  })
})
