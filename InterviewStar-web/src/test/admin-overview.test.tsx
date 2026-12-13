import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { SystemOverviewPage } from '../features/admin/SystemOverviewPage'
import { getAdminOverview } from '../api/admin'
import type { AdminDashboardOverview } from '../api/types'

vi.mock('../api/admin', () => ({
  getAdminOverview: vi.fn(),
}))

const overview: AdminDashboardOverview = {
  users: { total: 128, active: 120, disabled: 3, admins: 2, vip: 36, expiredVip: 9, banned: 5, newThisMonth: 18 },
  content: {
    totalBanks: 24, officialBanks: 8, personalBanks: 16, readyBanks: 20, draftBanks: 4,
    memberBanks: 6, totalQuestions: 486, officialQuestions: 320, personalQuestions: 166,
    memberQuestions: 92, newBanksThisMonth: 3, newQuestionsThisMonth: 41,
  },
  interviews: {
    total: 210, thisMonth: 27, active: 2, completed: 188, terminated: 8, interrupted: 5,
    failed: 7, reports: 181, weakPoints: 340,
  },
  membership: {
    vipUsers: 36, conversionRate: 28.1, paidOrders: 68, paidOrdersThisMonth: 9,
    paidRevenueFen: 135320, paidRevenueThisMonthFen: 17910, pendingOrders: 2,
  },
  imports: { total: 38, processing: 1, success: 31, partialSuccess: 3, failed: 3 },
  audit: { total: 145, today: 7, thisMonth: 32, failedToday: 1 },
  platform: { freeMonthlyInterviews: 1, memberMonthlyInterviews: 3, registrationGiftDays: 30, mockPaymentEnabled: true },
  recentOperations: [{
    id: 9,
    adminId: 2,
    adminAccount: 'admin',
    action: 'CREATE',
    resourceType: 'QUESTION_BANK',
    resourceId: '24',
    description: '新增官方题库',
    requestMethod: 'POST',
    requestPath: '/api/v1/questionBank/add',
    resultStatus: 'SUCCESS',
    durationMs: 12,
    createdAt: '2026-12-13T20:10:00',
  }],
  generatedAt: '2026-12-13T20:15:00',
}

describe('管理员系统总览', () => {
  beforeEach(() => {
    vi.mocked(getAdminOverview).mockResolvedValue(overview)
  })

  it('展示核心业务规模、会员占比与最近操作', async () => {
    render(<MemoryRouter><SystemOverviewPage /></MemoryRouter>)

    expect(await screen.findByText('全站核心规模')).toBeInTheDocument()
    expect(screen.getByText('有效会员')).toBeInTheDocument()
    expect(screen.getByText('会员占比 28.1% · 过期 9')).toBeInTheDocument()
    expect(screen.getByText('题库总量')).toBeInTheDocument()
    expect(screen.getByText('题目总量')).toBeInTheDocument()
    expect(screen.getByText('新增官方题库')).toBeInTheDocument()
    expect(screen.getByText('数据生成时间')).toBeInTheDocument()
  })
})
