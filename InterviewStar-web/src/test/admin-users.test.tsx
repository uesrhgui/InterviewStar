import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import { useAuthStore } from '../auth/authStore'
import { createUser, deleteUser, listUsers, updateUser } from '../api/users'
import { listBanks } from '../api/questions'
import type { ManagedUser } from '../api/types'

vi.mock('../api/users', () => ({
  listUsers: vi.fn(),
  createUser: vi.fn(),
  updateUser: vi.fn(),
  deleteUser: vi.fn(),
}))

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

const user: ManagedUser = {
  id: 7,
  userAccount: 'managed_user',
  userName: 'Managed User',
  userRole: 'USER',
  status: 'ENABLED',
  createTime: '2026-12-11T09:00:00',
}

function renderAt(path: string) {
  return render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
}

describe('管理员用户管理', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.mocked(listUsers).mockResolvedValue({ records: [user], total: 1, current: 1, size: 10 })
    vi.mocked(listBanks).mockResolvedValue({ records: [], total: 0, current: 1, size: 20 })
    vi.mocked(createUser).mockResolvedValue(8)
    vi.mocked(updateUser).mockResolvedValue(true)
    vi.mocked(deleteUser).mockResolvedValue(true)
  })

  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  it('管理员可以查看用户账号、角色和状态', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'ADMIN', userName: 'Admin' } })
    renderAt('/admin/users')

    expect(await screen.findByRole('heading', { name: '用户管理' })).toBeInTheDocument()
    expect(await screen.findByText('managed_user')).toBeInTheDocument()
    const table = screen.getByRole('table')
    expect(within(table).getByText('普通用户')).toBeInTheDocument()
    expect(within(table).getByText('正常')).toBeInTheDocument()
  })

  it('用户头像优先使用数据库 avatar_url', async () => {
    const avatarUrl = 'https://cdn.example.com/avatar.png'
    vi.mocked(listUsers).mockResolvedValue({
      records: [{ ...user, userAvatar: avatarUrl }],
      total: 1,
      current: 1,
      size: 10,
    })
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'ADMIN', userName: 'Admin' } })
    renderAt('/admin/users')

    const avatar = await screen.findByRole('img', { name: 'Managed User 的头像' })
    expect(avatar).toHaveAttribute('src', avatarUrl)
  })

  it('管理员可以新增用户并刷新列表', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'ADMIN', userName: 'Admin' } })
    renderAt('/admin/users')

    fireEvent.click(await screen.findByRole('button', { name: '新增用户' }))
    fireEvent.change(screen.getByLabelText('用户账号'), { target: { value: 'new_managed_user' } })
    fireEvent.change(screen.getByLabelText('昵称'), { target: { value: 'New User' } })
    fireEvent.click(screen.getByRole('button', { name: '保存用户' }))

    await waitFor(() => expect(createUser).toHaveBeenCalledWith(expect.objectContaining({
      userAccount: 'new_managed_user',
      userName: 'New User',
      userRole: 'USER',
    })))
    expect(await screen.findByText('已创建用户 #8')).toBeInTheDocument()
    expect(listUsers).toHaveBeenCalled()
  })

  it('管理员可以把用户角色调整为管理员', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'ADMIN', userName: 'Admin' } })
    renderAt('/admin/users')

    fireEvent.click(await screen.findByRole('button', { name: '编辑' }))
    fireEvent.change(screen.getByLabelText('角色'), { target: { value: 'ADMIN' } })
    fireEvent.click(screen.getByRole('button', { name: '保存用户' }))

    await waitFor(() => expect(updateUser).toHaveBeenCalledWith(expect.objectContaining({
      id: 7,
      userRole: 'ADMIN',
    })))
  })

  it('普通用户不能进入用户管理页面', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 2, userRole: 'USER', userName: 'User' } })
    renderAt('/admin/users')

    expect(await screen.findByRole('heading', { name: '官方题库' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: '用户管理' })).not.toBeInTheDocument()
    expect(listUsers).not.toHaveBeenCalled()
  })

  it('重复账号错误使用全局异常处理器返回的消息', async () => {
    useAuthStore.setState({ token: 'token', user: { id: 1, userRole: 'ADMIN', userName: 'Admin' } })
    vi.mocked(createUser).mockRejectedValue(new Error('用户账号重复'))
    renderAt('/admin/users')

    fireEvent.click(await screen.findByRole('button', { name: '新增用户' }))
    fireEvent.change(screen.getByLabelText('用户账号'), { target: { value: 'managed_user' } })
    fireEvent.click(screen.getByRole('button', { name: '保存用户' }))

    expect(await screen.findByText('用户账号重复')).toBeInTheDocument()
  })
})
