import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import { useAuthStore } from '../auth/authStore'
import { listBanks } from '../api/questions'
import type { QuestionBank } from '../api/types'

vi.mock('../api/questions', () => ({
  listBanks: vi.fn(),
  getBank: vi.fn(),
  listBankQuestions: vi.fn(),
  createBank: vi.fn(),
  updateBank: vi.fn(),
  deleteBank: vi.fn(),
  createQuestion: vi.fn(),
  updateQuestion: vi.fn(),
  deleteQuestion: vi.fn(),
  getQuestion: vi.fn(),
  uploadQuestions: vi.fn(),
  getImportTask: vi.fn(),
}))

const bank: QuestionBank = {
  id: 1,
  title: 'Java 题库',
  description: '基础与并发',
  ownerType: 'SYSTEM',
  visibility: 'PUBLIC',
  status: 'READY',
}

function renderAt(path: string) {
  return render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
}

describe('题库权限页面', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.mocked(listBanks).mockResolvedValue({ records: [bank], total: 1, current: 1, size: 10 })
  })

  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  it('普通用户的官方题库不显示编辑入口', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'USER' } })
    renderAt('/banks')

    expect(await screen.findByText('Java 题库')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '编辑题库' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '新建官方题库' })).not.toBeInTheDocument()
  })

  it('管理员可以维护官方题库', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'ADMIN' } })
    renderAt('/admin/banks')

    expect(await screen.findByRole('button', { name: '新建官方题库' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: '编辑题库' })).toBeInTheDocument()
  })

  it('个人题库所有者可以新建和编辑', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'USER' } })
    vi.mocked(listBanks).mockResolvedValue({
      records: [{ ...bank, ownerType: 'USER', visibility: 'PRIVATE' }],
      total: 1,
      current: 1,
      size: 10,
    })
    renderAt('/my/banks')

    expect(await screen.findByRole('button', { name: '新建个人题库' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: '编辑题库' })).toBeInTheDocument()
  })

  it('普通用户看到会员题库锁定态和会员解锁入口', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'USER' } })
    vi.mocked(listBanks).mockResolvedValue({
      records: [{ ...bank, memberOnly: true, accessible: false }],
      total: 1,
      current: 1,
      size: 10,
    })
    renderAt('/banks')

    expect(await screen.findByText('会员专享')).toBeInTheDocument()
    expect(screen.getByText('待解锁')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '会员解锁' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '查看题目' })).not.toBeInTheDocument()
  })

  it('401 会清理登录态并返回登录页', async () => {
    useAuthStore.setState({ token: 'expired', user: { id: 1, userRole: 'USER' } })
    vi.mocked(listBanks).mockRejectedValue({ status: 401, message: '未登录' })
    renderAt('/banks')

    expect(await screen.findByRole('heading', { name: '登录 InterviewStar' })).toBeInTheDocument()
    expect(screen.getByRole('img', { name: 'InterviewStar 图标' })).toHaveAttribute(
      'src',
      'https://bu.dusays.com/2026/07/23/6a6213354b44a.jpg',
    )
    expect(useAuthStore.getState().token).toBeNull()
  })
})
