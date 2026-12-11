import { useEffect, useState } from 'react'
import { getWeakPoints } from '../../api/reports'
import { getSignInDays, signIn, updateMyProfile } from '../../api/platformAuth'
import { useAuthStore } from '../../auth/authStore'
import type { WeakPoint } from '../../api/types'

export function ProfilePage() {
  const user = useAuthStore((state) => state.user)
  const setUser = useAuthStore((state) => state.setUser)
  const [nickname, setNickname] = useState(user?.userName || '')
  const [message, setMessage] = useState('')
  const [days, setDays] = useState<number[]>([])
  const [weakPoints, setWeakPoints] = useState<WeakPoint[]>([])

  async function load() {
    try {
      setDays(await getSignInDays())
      setWeakPoints(await getWeakPoints())
    } catch (reason) {
      setMessage(reason instanceof Error ? reason.message : '个人数据加载失败')
    }
  }

  useEffect(() => { void load() }, [])

  async function handleSignIn() {
    await signIn()
    setMessage('今日签到成功')
    await load()
  }

  async function saveProfile() {
    await updateMyProfile({ userName: nickname })
    setUser({ ...user!, userName: nickname })
    setMessage('资料已保存')
  }

  return (
    <section className="stack">
      <div className="page-heading"><h1>个人中心</h1><button className="button primary" onClick={handleSignIn}>每日签到</button></div>
      <div className="panel form-grid">
        <label>昵称<input value={nickname} onChange={(event) => setNickname(event.target.value)} /></label>
        <button className="button" onClick={saveProfile}>保存资料</button>
      </div>
      <div className="panel">
        <h2>本年度签到</h2>
        <p className="muted">已签到 {days.length} 天：{days.slice(-20).join('、')}</p>
      </div>
      <div className="panel">
        <h2>近期薄弱点</h2>
        {weakPoints.length === 0 ? <p className="muted">暂无记录，完成面试后会按得分更新。</p> : (
          <div className="tag-row">{weakPoints.map((point) => <span className="tag" key={point.id}>{point.topic} · {point.latestScore}分</span>)}</div>
        )}
      </div>
      {message && <p className="form-error">{message}</p>}
    </section>
  )
}
