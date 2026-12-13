import { useEffect, useState } from 'react'
import { createUser, deleteUser, listUsers, updateUser } from '../../api/users'
import { useAuthStore } from '../../auth/authStore'
import type { ManagedUser, UserRole } from '../../api/types'

const ROLE_LABELS: Record<UserRole, string> = {
  USER: '普通用户',
  ADMIN: '管理员',
  BAN: '已封禁',
}

interface UserFilters {
  userAccount: string
  userName: string
  userRole: '' | UserRole
}

interface UserForm {
  userAccount: string
  userName: string
  userAvatar: string
  userProfile: string
  userRole: UserRole
}

const EMPTY_FORM: UserForm = {
  userAccount: '',
  userName: '',
  userAvatar: '',
  userProfile: '',
  userRole: 'USER',
}

function formatTime(value?: string) {
  if (!value) return '暂无'
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(value))
}

function userInitials(user: ManagedUser) {
  return (user.userName || user.userAccount || String(user.id)).slice(0, 1).toUpperCase()
}

function UserAvatar({ user }: { user: ManagedUser }) {
  const [failed, setFailed] = useState(false)
  const displayName = user.userName || user.userAccount || `用户 ${user.id}`

  if (!user.userAvatar || failed) {
    return <span className="user-avatar" aria-hidden="true">{userInitials(user)}</span>
  }

  return (
    <img
      className="user-avatar"
      src={user.userAvatar}
      alt={`${displayName} 的头像`}
      loading="lazy"
      referrerPolicy="no-referrer"
      onError={() => setFailed(true)}
    />
  )
}

export function AdminUsersPage() {
  const currentUser = useAuthStore((state) => state.user)
  const [users, setUsers] = useState<ManagedUser[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [draftAccount, setDraftAccount] = useState('')
  const [draftName, setDraftName] = useState('')
  const [draftRole, setDraftRole] = useState<'' | UserRole>('')
  const [filters, setFilters] = useState<UserFilters>({ userAccount: '', userName: '', userRole: '' })
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [refreshToken, setRefreshToken] = useState(0)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [editor, setEditor] = useState<'create' | 'edit' | null>(null)
  const [editingUser, setEditingUser] = useState<ManagedUser | null>(null)
  const [form, setForm] = useState<UserForm>(EMPTY_FORM)
  const pageSize = 10

  useEffect(() => {
    let active = true
    listUsers({
      userAccount: filters.userAccount || undefined,
      userName: filters.userName || undefined,
      userRole: filters.userRole || undefined,
      current: page,
      pageSize,
      sortField: 'createTime',
      sortOrder: 'descend',
    }).then((result) => {
      if (!active) return
      setUsers(result.records)
      setTotal(result.total)
    }).catch((reason: unknown) => {
      if (!active) return
      setError(reason instanceof Error ? reason.message : '用户列表加载失败')
    }).finally(() => {
      if (active) setLoading(false)
    })
    return () => {
      active = false
    }
  }, [filters, page, refreshToken])

  function closeEditor() {
    setEditor(null)
    setEditingUser(null)
    setForm(EMPTY_FORM)
  }

  function openCreate() {
    setError('')
    setNotice('')
    setEditingUser(null)
    setForm(EMPTY_FORM)
    setEditor('create')
  }

  function openEdit(user: ManagedUser) {
    setError('')
    setNotice('')
    setEditingUser(user)
    setForm({
      userAccount: user.userAccount,
      userName: user.userName || '',
      userAvatar: user.userAvatar || '',
      userProfile: user.userProfile || '',
      userRole: user.userRole,
    })
    setEditor('edit')
  }

  function submitFilters(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setLoading(true)
    setError('')
    setPage(1)
    setFilters({
      userAccount: draftAccount.trim(),
      userName: draftName.trim(),
      userRole: draftRole,
    })
  }

  function resetFilters() {
    setLoading(true)
    setError('')
    setDraftAccount('')
    setDraftName('')
    setDraftRole('')
    setPage(1)
    setFilters({ userAccount: '', userName: '', userRole: '' })
  }

  function changePage(nextPage: number) {
    setLoading(true)
    setError('')
    setPage(nextPage)
  }

  async function saveUser(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSaving(true)
    setError('')
    setNotice('')
    try {
      if (editor === 'edit' && editingUser) {
        await updateUser({
          id: editingUser.id,
          userName: form.userName.trim() || undefined,
          userAvatar: form.userAvatar.trim() || undefined,
          userProfile: form.userProfile.trim() || undefined,
          userRole: form.userRole,
        })
        setNotice(`已更新 ${form.userName.trim() || editingUser.userAccount}`)
      } else {
        const id = await createUser({
          userAccount: form.userAccount.trim(),
          userName: form.userName.trim() || undefined,
          userAvatar: form.userAvatar.trim() || undefined,
          userRole: form.userRole,
        })
        setNotice(`已创建用户 #${id}`)
      }
      closeEditor()
      setLoading(true)
      setRefreshToken((value) => value + 1)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '保存用户失败')
    } finally {
      setSaving(false)
    }
  }

  async function removeUser(user: ManagedUser) {
    if (user.id === currentUser?.id) return
    if (!window.confirm(`确认删除用户“${user.userName || user.userAccount}”？`)) return
    setError('')
    setNotice('')
    setSaving(true)
    try {
      await deleteUser(user.id)
      setNotice(`已删除 ${user.userName || user.userAccount}`)
      if (users.length === 1 && page > 1) {
        changePage(page - 1)
      } else {
        setLoading(true)
        setRefreshToken((value) => value + 1)
      }
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '删除用户失败')
    } finally {
      setSaving(false)
    }
  }

  const pageCount = Math.max(1, Math.ceil(total / pageSize))

  return (
    <section className="stack">
      <div className="page-heading">
        <div>
          <h1>用户管理</h1>
          <p className="muted">维护平台账号、角色与基础资料，封禁账号将拒绝后续登录。</p>
        </div>
        <button className="button primary" onClick={openCreate}>新增用户</button>
      </div>

      {editor && (
        <form className="panel user-editor" onSubmit={saveUser}>
          <div className="user-editor-heading">
            <div>
              <h2>{editor === 'create' ? '新增用户' : '编辑用户'}</h2>
              <p className="muted">
                {editor === 'create' ? '新账号默认密码为 12345678。' : `账号 ${editingUser?.userAccount}`}
              </p>
            </div>
            <button type="button" className="text-button" onClick={closeEditor}>关闭</button>
          </div>
          <div className="form-grid">
            <label>
              用户账号
              <input
                value={form.userAccount}
                onChange={(event) => setForm({ ...form, userAccount: event.target.value })}
                minLength={4}
                maxLength={50}
                required
                disabled={editor === 'edit'}
              />
            </label>
            <label>
              昵称
              <input
                value={form.userName}
                onChange={(event) => setForm({ ...form, userName: event.target.value })}
                maxLength={128}
              />
            </label>
            <label>
              角色
              <select
                value={form.userRole}
                onChange={(event) => setForm({ ...form, userRole: event.target.value as UserRole })}
                disabled={editingUser?.id === currentUser?.id}
              >
                <option value="USER">普通用户</option>
                <option value="ADMIN">管理员</option>
                <option value="BAN">封禁用户</option>
              </select>
            </label>
            <label>
              头像地址
              <input
                value={form.userAvatar}
                onChange={(event) => setForm({ ...form, userAvatar: event.target.value })}
                maxLength={2048}
                placeholder="https://"
              />
            </label>
            {editor === 'edit' && (
              <label className="user-profile-field">
                用户简介
                <textarea
                  value={form.userProfile}
                  onChange={(event) => setForm({ ...form, userProfile: event.target.value })}
                  maxLength={1024}
                />
              </label>
            )}
          </div>
          <div className="user-editor-actions">
            <button type="button" className="button" onClick={closeEditor}>取消</button>
            <button type="submit" className="button primary" disabled={saving}>
              {saving ? '保存中…' : '保存用户'}
            </button>
          </div>
        </form>
      )}

      {notice && <p className="success-text">{notice}</p>}
      {error && <p className="form-error">{error}</p>}

      <div className="panel user-management-panel">
        <form className="user-filter-grid" onSubmit={submitFilters}>
          <label>
            账号筛选
            <input value={draftAccount} onChange={(event) => setDraftAccount(event.target.value)} placeholder="搜索账号" />
          </label>
          <label>
            昵称筛选
            <input value={draftName} onChange={(event) => setDraftName(event.target.value)} placeholder="搜索昵称" />
          </label>
          <label>
            角色筛选
            <select value={draftRole} onChange={(event) => setDraftRole(event.target.value as '' | UserRole)}>
              <option value="">全部角色</option>
              <option value="USER">普通用户</option>
              <option value="ADMIN">管理员</option>
              <option value="BAN">封禁用户</option>
            </select>
          </label>
          <div className="user-filter-actions">
            <button className="button">筛选</button>
            <button type="button" className="text-button" onClick={resetFilters}>重置</button>
          </div>
        </form>

        <div className="user-table-meta">
          <span>共 {total} 位用户</span>
          <span>第 {page} / {pageCount} 页</span>
        </div>

        {loading ? <p className="muted">加载中…</p> : users.length === 0 ? (
          <p className="muted user-empty">没有符合当前条件的用户</p>
        ) : (
          <div className="user-table-wrap">
            <table className="user-table">
              <thead>
                <tr>
                  <th>用户</th>
                  <th>账号</th>
                  <th>角色</th>
                  <th>状态</th>
                  <th>创建时间</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {users.map((user) => {
                  const isSelf = user.id === currentUser?.id
                  return (
                    <tr key={user.id}>
                      <td>
                        <div className="user-identity">
                          <UserAvatar user={user} />
                          <div>
                            <strong>{user.userName || '未设置昵称'}</strong>
                            <span>#{user.id}</span>
                          </div>
                        </div>
                      </td>
                      <td className="user-account">{user.userAccount}</td>
                      <td><span className={`role-pill role-${user.userRole.toLowerCase()}`}>{ROLE_LABELS[user.userRole]}</span></td>
                      <td><span className={`status-pill ${user.status === 'ENABLED' && user.userRole !== 'BAN' ? 'enabled' : 'disabled'}`}>
                        {user.status === 'ENABLED' && user.userRole !== 'BAN' ? '正常' : '不可用'}
                      </span></td>
                      <td className="user-created">{formatTime(user.createTime)}</td>
                      <td>
                        <div className="user-row-actions">
                          <button className="text-button" onClick={() => openEdit(user)}>{isSelf ? '查看资料' : '编辑'}</button>
                          <button
                            className="text-button danger-text"
                            onClick={() => void removeUser(user)}
                            disabled={isSelf || saving}
                            title={isSelf ? '不能删除当前登录账号' : undefined}
                          >
                            删除
                          </button>
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}

        <div className="user-pagination">
          <button className="button" disabled={page <= 1 || loading} onClick={() => changePage(page - 1)}>上一页</button>
          <button className="button" disabled={page >= pageCount || loading} onClick={() => changePage(page + 1)}>下一页</button>
        </div>
      </div>
    </section>
  )
}
