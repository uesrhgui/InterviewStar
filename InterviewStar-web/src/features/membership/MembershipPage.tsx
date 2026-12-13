import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { createMembershipOrder, getMembershipStatus, mockPayMembershipOrder } from '../../api/membership'
import { useAuthStore } from '../../auth/authStore'
import type { MembershipStatus } from '../../api/types'

function formatDateTime(value?: string) {
  if (!value) return '尚未开通'
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date(value))
}

export function MembershipPage() {
  const user = useAuthStore((state) => state.user)
  const setUser = useAuthStore((state) => state.setUser)
  const [status, setStatus] = useState<MembershipStatus | null>(null)
  const [loading, setLoading] = useState(true)
  const [paying, setPaying] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  useEffect(() => {
    let active = true
    getMembershipStatus()
      .then((value) => {
        if (active) setStatus(value)
      })
      .catch((reason) => {
        if (active) setError(reason instanceof Error ? reason.message : '会员状态加载失败')
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => { active = false }
  }, [])

  async function purchase() {
    if (!status || !user) return
    setPaying(true)
    setError('')
    setNotice('')
    try {
      const order = await createMembershipOrder(status.planCode)
      const updated = await mockPayMembershipOrder(order.orderNo)
      setStatus(updated)
      setUser({ ...user, memberExpireAt: updated.memberExpireAt })
      setNotice(`模拟支付成功，会员有效期至 ${formatDateTime(updated.memberExpireAt)}`)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '模拟支付失败')
    } finally {
      setPaying(false)
    }
  }

  const progress = status && status.monthlyInterviewLimit > 0
    ? Math.min(status.monthlyInterviewUsed / status.monthlyInterviewLimit * 100, 100)
    : 0
  const exhausted = Boolean(status && !status.unlimited && status.monthlyInterviewRemaining <= 0)
  const admin = user?.userRole === 'ADMIN'

  if (loading) return <p className="muted">会员状态加载中…</p>

  return (
    <section className="stack membership-page">
      <div className="page-heading">
        <div>
          <h1>会员中心</h1>
          <p className="muted">会员内容、月度面试额度与账户权益在这里统一管理。</p>
        </div>
        <Link className="button" to="/interviews/new">前往 AI 面试</Link>
      </div>

      {error && <p className="form-error">{error}</p>}
      {notice && <p className="success-text">{notice}</p>}

      {status && (
        <>
          <section className="panel membership-hero">
            <div className="membership-identity">
              <span className={`membership-seal ${status.memberActive ? 'active' : ''}`}>
                {admin ? 'ADMIN' : status.memberActive ? 'MEMBER' : 'FREE'}
              </span>
              <div>
                <p className="membership-eyebrow">{admin ? '管理员权益' : status.memberActive ? '有效会员' : '普通用户'}</p>
                <h2>{admin ? '内容与面试次数不受限制' : status.memberActive ? '会员权益已生效' : '开通会员解锁完整题库'}</h2>
                <p className="muted">
                  {admin ? '管理员无需购买会员。' : `当前有效期：${formatDateTime(status.memberExpireAt)}`}
                </p>
              </div>
            </div>

            <div className="quota-panel">
              <div className="quota-heading">
                <span>本月 AI 面试</span>
                <strong>{status.unlimited ? '不限' : `${status.monthlyInterviewUsed} / ${status.monthlyInterviewLimit}`}</strong>
              </div>
              <div className="quota-track" aria-label="本月 AI 面试额度">
                <span style={{ width: `${status.unlimited ? 100 : progress}%` }} />
              </div>
              <p>{status.unlimited
                ? '管理员可随时创建 AI 面试'
                : exhausted
                  ? '本月额度已用完，下月自动恢复'
                  : `本月还可进行 ${status.monthlyInterviewRemaining} 次 AI 面试`}</p>
            </div>
          </section>

          {!admin && (
            <section className="panel membership-plan">
              <div>
                <p className="membership-eyebrow">月度会员</p>
                <h2>{status.planName}</h2>
                <p className="muted">开通后可访问会员题库与会员题目，每月获得 {status.memberMonthlyInterviews} 次 AI 面试额度。</p>
                <div className="tag-row">
                  <span className="tag member-tag">会员题库</span>
                  <span className="tag member-tag">会员题目</span>
                  <span className="tag">每月 {status.memberMonthlyInterviews} 次面试</span>
                  <span className="tag">有效期 {status.durationDays} 天</span>
                </div>
              </div>
              <div className="membership-price">
                <span className="membership-currency">¥</span>
                <strong>{(status.priceFen / 100).toFixed(2)}</strong>
                <span className="muted">/ {status.durationDays} 天</span>
              </div>
              <div className="membership-action">
                <button
                  className="button primary"
                  disabled={paying || !status.mockPaymentEnabled}
                  onClick={() => void purchase()}
                >
                  {paying ? '模拟支付处理中…' : status.mockPaymentEnabled ? '模拟支付并开通' : '支付通道接入中'}
                </button>
                <p className="muted">当前为模拟支付，不会产生真实扣款；重复开通会顺延有效期。</p>
              </div>
            </section>
          )}
        </>
      )}
    </section>
  )
}
