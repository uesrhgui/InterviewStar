import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { createBank, listBanks } from '../../api/questions'
import { useAuthStore } from '../../auth/authStore'
import type { QuestionBank } from '../../api/types'

interface BanksPageProps {
  mine?: boolean
  admin?: boolean
}

export function BanksPage({ mine = false, admin = false }: BanksPageProps) {
  const navigate = useNavigate()
  const user = useAuthStore((state) => state.user)
  const [banks, setBanks] = useState<QuestionBank[]>([])
  const [keyword, setKeyword] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [showCreate, setShowCreate] = useState(false)
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [memberOnly, setMemberOnly] = useState(false)
  const canCreate = mine || user?.userRole === 'ADMIN'

  const load = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      const page = await listBanks(mine ? 'MINE' : 'OFFICIAL', keyword)
      setBanks(page.records)
    } catch (reason) {
      if (typeof reason === 'object' && reason !== null && 'status' in reason && reason.status === 401) {
        useAuthStore.getState().clearAuth()
      }
      setError(reason instanceof Error ? reason.message : '题库加载失败')
    } finally {
      setLoading(false)
    }
  }, [keyword, mine])

  useEffect(() => { void load() }, [load])

  async function create() {
    if (!title.trim()) return
    await createBank({ title, description, memberOnly: !mine && admin ? memberOnly : undefined }, !mine && admin)
    setShowCreate(false)
    setTitle('')
    setDescription('')
    setMemberOnly(false)
    await load()
  }

  return (
    <section>
      <div className="page-heading">
        <div>
          <h1>{mine ? '我的题库' : admin ? '官方题库管理' : '官方题库'}</h1>
          <p className="muted">{mine ? '管理个人题目、文件导入和可见范围' : '公开官方题目对所有用户只读，管理员可维护'}</p>
        </div>
        {canCreate && (
          <button className="button primary" onClick={() => setShowCreate(!showCreate)}>
            {mine ? '新建个人题库' : '新建官方题库'}
          </button>
        )}
      </div>

      {showCreate && (
        <div className="panel form-grid">
          <label>题库名称<input value={title} onChange={(event) => setTitle(event.target.value)} /></label>
          <label>简介<input value={description} onChange={(event) => setDescription(event.target.value)} /></label>
          {!mine && admin && (
            <label className="member-toggle">
              <input type="checkbox" checked={memberOnly} onChange={(event) => setMemberOnly(event.target.checked)} />
              设为会员专享题库
            </label>
          )}
          <button className="button primary" onClick={create}>保存</button>
        </div>
      )}

      <form className="search-row" onSubmit={(event) => { event.preventDefault(); void load() }}>
        <input placeholder="搜索题库名称" value={keyword} onChange={(event) => setKeyword(event.target.value)} />
        <button className="button">搜索</button>
      </form>
      {error && <p className="form-error">{error}</p>}
      {loading ? <p className="muted">加载中…</p> : (
        <div className="card-grid">
          {banks.map((bank) => {
            const canEdit = mine || user?.userRole === 'ADMIN'
            const locked = bank.accessible === false
            return (
              <article className={`bank-card ${locked ? 'member-locked' : ''}`} key={bank.id}>
                <button className="card-title" onClick={() => navigate(locked ? '/membership' : `/banks/${bank.id}`)}>{bank.title}</button>
                <p>{bank.description || '暂无简介'}</p>
                <div className="tag-row">
                  <span className="tag">{bank.status}</span>
                  <span className="tag">{bank.visibility}</span>
                  {bank.memberOnly && <span className="tag member-tag">会员专享</span>}
                  {locked && <span className="tag member-lock-tag">待解锁</span>}
                </div>
                <div className="card-actions">
                  <button className="button" onClick={() => navigate(locked ? '/membership' : `/banks/${bank.id}`)}>
                    {locked ? '会员解锁' : '查看题目'}
                  </button>
                  {canEdit && <button className="button" onClick={() => navigate(`/banks/${bank.id}`)}>编辑题库</button>}
                </div>
              </article>
            )
          })}
          {banks.length === 0 && <p className="muted">暂无题库</p>}
        </div>
      )}
    </section>
  )
}
