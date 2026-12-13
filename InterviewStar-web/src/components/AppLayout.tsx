import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { logout } from '../api/platformAuth'
import { useAuthStore } from '../auth/authStore'

export function AppLayout() {
  const user = useAuthStore((state) => state.user)
  const clearAuth = useAuthStore((state) => state.clearAuth)
  const navigate = useNavigate()

  async function handleLogout() {
    try {
      await logout()
    } finally {
      clearAuth()
      navigate('/banks')
    }
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <NavLink to="/banks" className="brand">InterviewStar</NavLink>
        <nav className="nav-links">
          <NavLink to="/banks">官方题库</NavLink>
          <NavLink to="/my/banks">我的题库</NavLink>
          <NavLink to="/interviews/new">AI 面试</NavLink>
          <NavLink to="/interviews" end>历史记录</NavLink>
          <NavLink to="/membership">会员中心</NavLink>
          <NavLink to="/profile">个人中心</NavLink>
          {user?.userRole === 'ADMIN' && (
            <>
              <NavLink to="/admin/dashboard">系统总览</NavLink>
              <NavLink to="/admin/banks">题库管理</NavLink>
              <NavLink to="/admin/users">用户管理</NavLink>
              <NavLink to="/admin/audit-logs">操作日志</NavLink>
            </>
          )}
        </nav>
        <div className="user-area">
          <span>{user?.userName || '用户'}{user?.userRole === 'ADMIN' ? ' · 管理员' : ''}</span>
          <button className="text-button" onClick={handleLogout}>退出</button>
        </div>
      </header>
      <main className="page-container"><Outlet /></main>
    </div>
  )
}
