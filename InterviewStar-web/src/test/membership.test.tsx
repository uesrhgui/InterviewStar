import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MembershipPage } from '../features/membership/MembershipPage'
import { useAuthStore } from '../auth/authStore'
import { createMembershipOrder, getMembershipStatus, mockPayMembershipOrder } from '../api/membership'
import type { MembershipStatus } from '../api/types'

vi.mock('../api/membership', () => ({
  getMembershipStatus: vi.fn(),
  createMembershipOrder: vi.fn(),
  mockPayMembershipOrder: vi.fn(),
}))

const freeStatus: MembershipStatus = {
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
}

const memberStatus: MembershipStatus = {
  ...freeStatus,
  memberActive: true,
  memberExpireAt: '2027-01-12T10:00:00',
  monthlyInterviewLimit: 3,
  monthlyInterviewRemaining: 2,
}

describe('会员中心', () => {
  beforeEach(() => {
    vi.mocked(getMembershipStatus).mockResolvedValue(freeStatus)
    vi.mocked(createMembershipOrder).mockResolvedValue({
      orderNo: 'MS-TEST-001',
      planCode: 'monthly',
      planName: '面试会员',
      amountFen: 1990,
      durationDays: 30,
      channel: 'MOCK',
      status: 'PENDING',
    })
    vi.mocked(mockPayMembershipOrder).mockResolvedValue(memberStatus)
  })

  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  it('展示额度并完成模拟支付', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'USER' } })
    render(<MemoryRouter><MembershipPage /></MemoryRouter>)

    expect(await screen.findByText('本月 AI 面试')).toBeInTheDocument()
    expect(screen.getByText('1 / 1')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '模拟支付并开通' }))

    await waitFor(() => expect(createMembershipOrder).toHaveBeenCalledWith('monthly'))
    await waitFor(() => expect(mockPayMembershipOrder).toHaveBeenCalledWith('MS-TEST-001'))
    expect(screen.getByText('会员权益已生效')).toBeInTheDocument()
    expect(useAuthStore.getState().user?.memberExpireAt).toBe('2027-01-12T10:00:00')
  })

  it('管理员显示不限次数且不显示购买按钮', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 2, userRole: 'ADMIN' } })
    vi.mocked(getMembershipStatus).mockResolvedValue({
      ...freeStatus,
      unlimited: true,
      monthlyInterviewLimit: -1,
      monthlyInterviewRemaining: -1,
    })
    render(<MemoryRouter><MembershipPage /></MemoryRouter>)

    expect(await screen.findByText('不限')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '模拟支付并开通' })).not.toBeInTheDocument()
  })
})
