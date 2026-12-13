import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AdminOperationLogsPage } from '../features/admin/AdminOperationLogsPage'
import { listAdminOperationLogs } from '../api/admin'

vi.mock('../api/admin', () => ({
  listAdminOperationLogs: vi.fn(),
}))

describe('管理员操作日志', () => {
  beforeEach(() => {
    vi.mocked(listAdminOperationLogs).mockResolvedValue({
      records: [{
        id: 1,
        adminId: 2,
        adminAccount: 'admin',
        action: 'CREATE',
        resourceType: 'QUESTION_BANK',
        resourceId: '31',
        description: '新增官方题库',
        requestMethod: 'POST',
        requestPath: '/api/v1/questionBank/add',
        resultStatus: 'SUCCESS',
        durationMs: 14,
        ipAddress: '127.0.0.1',
        traceId: 'trace-1',
        createdAt: '2026-12-13T20:20:00',
      }],
      total: 1,
      current: 1,
      size: 20,
    })
  })

  it('展示审计详情并可提交筛选条件', async () => {
    render(<MemoryRouter><AdminOperationLogsPage /></MemoryRouter>)

    expect(await screen.findByText('新增官方题库')).toBeInTheDocument()
    expect(screen.getByText('admin')).toBeInTheDocument()
    expect(within(screen.getByRole('table')).getByText('题库')).toBeInTheDocument()
    expect(screen.getByText('trace-1')).toBeInTheDocument()

    vi.mocked(listAdminOperationLogs).mockClear()
    fireEvent.change(screen.getByLabelText('操作类型'), { target: { value: 'CREATE' } })
    fireEvent.click(screen.getByRole('button', { name: '查询日志' }))

    await waitFor(() => expect(listAdminOperationLogs).toHaveBeenCalledWith(expect.objectContaining({
      current: 1,
      pageSize: 20,
      action: 'CREATE',
    })))
  })
})
