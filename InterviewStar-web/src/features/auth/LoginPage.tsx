import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { login, register } from '../../api/platformAuth'
import { useAuthStore } from '../../auth/authStore'

export function LoginPage() {
  const [isRegister, setIsRegister] = useState(false)
  const [account, setAccount] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const setSession = useAuthStore((state) => state.setSession)
  const navigate = useNavigate()

  async function submit(event: React.FormEvent) {
    event.preventDefault()
    setError('')
    setLoading(true)
    try {
      if (isRegister) {
        await register(account, password, confirm)
        const user = await login(account, password)
        setSession(user.token || '', user)
      } else {
        const user = await login(account, password)
        setSession(user.token || '', user)
      }
      navigate('/banks')
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '登录失败，请稍后重试')
    } finally {
      setLoading(false)
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-card">
        <div className="brand-mark">星</div>
        <h1>登录 InterviewStar</h1>
        <p className="muted">题库练习、AI 模拟面试与复习闭环</p>
        <form onSubmit={submit} className="stack">
          <label>
            账号
            <input value={account} onChange={(event) => setAccount(event.target.value)} minLength={4} required />
          </label>
          <label>
            密码
            <input type="password" value={password} onChange={(event) => setPassword(event.target.value)} minLength={8} required />
          </label>
          {isRegister && (
            <label>
              确认密码
              <input type="password" value={confirm} onChange={(event) => setConfirm(event.target.value)} minLength={8} required />
            </label>
          )}
          {error && <p className="form-error">{error}</p>}
          <button className="button primary" disabled={loading}>{loading ? '请稍候…' : isRegister ? '注册并登录' : '登录'}</button>
        </form>
        <button className="text-button" onClick={() => { setIsRegister(!isRegister); setError('') }}>
          {isRegister ? '已有账号，返回登录' : '没有账号？注册'}
        </button>
      </section>
    </main>
  )
}
