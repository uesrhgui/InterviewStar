import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getAdminOverview } from '../../api/admin'
import type { AdminDashboardOverview, AdminOperationLog } from '../../api/types'

const ACTION_LABELS: Record<AdminOperationLog['action'], string> = {
  CREATE: '新增',
  UPDATE: '更新',
  DELETE: '删除',
  IMPORT: '导入',
}

function formatNumber(value: number) {
  return new Intl.NumberFormat('zh-CN').format(value)
}

function formatMoney(fen: number) {
  return new Intl.NumberFormat('zh-CN', {
    style: 'currency',
    currency: 'CNY',
    minimumFractionDigits: 2,
  }).format(fen / 100)
}

function formatDateTime(value: string) {
  return new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(value))
}

function percent(part: number, total: number) {
  if (!total) return 0
  return Math.min(part / total * 100, 100)
}

function Metric({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div className="admin-metric">
      <span>{label}</span>
      <strong>{value}</strong>
      {note && <small>{note}</small>}
    </div>
  )
}

export function SystemOverviewPage() {
  const [overview, setOverview] = useState<AdminDashboardOverview | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [refreshKey, setRefreshKey] = useState(0)

  useEffect(() => {
    let active = true
    getAdminOverview()
      .then((value) => {
        if (active) {
          setOverview(value)
          setError('')
        }
      })
      .catch((reason: unknown) => {
        if (active) setError(reason instanceof Error ? reason.message : '系统总览加载失败')
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => { active = false }
  }, [refreshKey])

  function refresh() {
    setLoading(true)
    setRefreshKey((value) => value + 1)
  }

  return (
    <section className="stack admin-overview-page">
      <div className="page-heading">
        <div>
          <p className="membership-eyebrow">ADMIN CONTROL</p>
          <h1>系统总览</h1>
          <p className="muted">用户、会员、内容、面试与操作行为的实时运行快照。</p>
        </div>
        <div className="card-actions">
          <Link className="button" to="/admin/audit-logs">查看操作日志</Link>
          <button className="button primary" onClick={refresh} disabled={loading}>
            {loading ? '刷新中…' : '刷新数据'}
          </button>
        </div>
      </div>

      {error && <p className="form-error">{error}</p>}
      {loading && !overview && <p className="muted">系统数据加载中…</p>}

      {overview && (
        <>
          <section className="panel admin-overview-hero">
            <div>
              <span className="overview-live-pill"><i /> 数据已同步</span>
              <h2>全站核心规模</h2>
              <p className="muted">
                当前共有 {formatNumber(overview.users.total)} 名用户，其中
                {formatNumber(overview.users.vip)} 名有效会员；题库和题目规模持续变化。
              </p>
            </div>
            <div className="overview-time">
              <span>数据生成时间</span>
              <strong>{formatDateTime(overview.generatedAt)}</strong>
              <small>{overview.platform.mockPaymentEnabled ? '模拟支付已开启' : '模拟支付已关闭'}</small>
            </div>
          </section>

          <div className="admin-kpi-grid">
            <article className="panel admin-kpi">
              <span className="admin-kpi-label">用户总数</span>
              <strong className="admin-kpi-value">{formatNumber(overview.users.total)}</strong>
              <div className="admin-progress"><span style={{ width: `${percent(overview.users.active, overview.users.total)}%` }} /></div>
              <small>启用 {formatNumber(overview.users.active)} · 本月新增 {formatNumber(overview.users.newThisMonth)}</small>
            </article>
            <article className="panel admin-kpi is-member">
              <span className="admin-kpi-label">有效会员</span>
              <strong className="admin-kpi-value">{formatNumber(overview.users.vip)}</strong>
              <div className="admin-progress"><span style={{ width: `${overview.membership.conversionRate}%` }} /></div>
              <small>会员占比 {overview.membership.conversionRate.toFixed(1)}% · 过期 {formatNumber(overview.users.expiredVip)}</small>
            </article>
            <article className="panel admin-kpi">
              <span className="admin-kpi-label">题库总量</span>
              <strong className="admin-kpi-value">{formatNumber(overview.content.totalBanks)}</strong>
              <div className="admin-progress"><span style={{ width: `${percent(overview.content.officialBanks, overview.content.totalBanks)}%` }} /></div>
              <small>官方 {formatNumber(overview.content.officialBanks)} · 会员专享 {formatNumber(overview.content.memberBanks)}</small>
            </article>
            <article className="panel admin-kpi">
              <span className="admin-kpi-label">题目总量</span>
              <strong className="admin-kpi-value">{formatNumber(overview.content.totalQuestions)}</strong>
              <div className="admin-progress"><span style={{ width: `${percent(overview.content.officialQuestions, overview.content.totalQuestions)}%` }} /></div>
              <small>官方 {formatNumber(overview.content.officialQuestions)} · 会员专享 {formatNumber(overview.content.memberQuestions)}</small>
            </article>
          </div>

          <div className="admin-overview-grid">
            <section className="panel admin-section-panel">
              <div className="admin-section-heading">
                <div><h2>用户结构</h2><p className="muted">账号状态、角色和本月增长</p></div>
                <span className="tag">{formatNumber(overview.users.disabled)} 个禁用账号</span>
              </div>
              <div className="admin-metric-grid">
                <Metric label="普通用户" value={formatNumber(Math.max(overview.users.total - overview.users.admins - overview.users.banned, 0))} />
                <Metric label="管理员" value={formatNumber(overview.users.admins)} />
                <Metric label="本月新增" value={formatNumber(overview.users.newThisMonth)} />
                <Metric label="封禁账号" value={formatNumber(overview.users.banned)} />
              </div>
            </section>

            <section className="panel admin-section-panel">
              <div className="admin-section-heading">
                <div><h2>内容结构</h2><p className="muted">题库归属、状态和会员内容占比</p></div>
                <span className="tag member-tag">会员内容受控</span>
              </div>
              <div className="admin-metric-grid">
                <Metric label="官方题库" value={formatNumber(overview.content.officialBanks)} note={`${formatNumber(overview.content.readyBanks)} 个已就绪`} />
                <Metric label="个人题库" value={formatNumber(overview.content.personalBanks)} />
                <Metric label="本月新增题库" value={formatNumber(overview.content.newBanksThisMonth)} />
                <Metric label="本月新增题目" value={formatNumber(overview.content.newQuestionsThisMonth)} />
              </div>
            </section>

            <section className="panel admin-section-panel">
              <div className="admin-section-heading">
                <div><h2>AI 面试</h2><p className="muted">会话状态、报告沉淀与薄弱点</p></div>
                <Link className="text-button" to="/interviews">查看历史</Link>
              </div>
              <div className="admin-metric-grid">
                <Metric label="累计面试" value={formatNumber(overview.interviews.total)} note={`本月 ${formatNumber(overview.interviews.thisMonth)} 场`} />
                <Metric label="进行中" value={formatNumber(overview.interviews.active)} />
                <Metric label="已完成" value={formatNumber(overview.interviews.completed)} />
                <Metric label="异常结束" value={formatNumber(overview.interviews.interrupted + overview.interviews.failed)} />
                <Metric label="评估报告" value={formatNumber(overview.interviews.reports)} />
                <Metric label="薄弱点记录" value={formatNumber(overview.interviews.weakPoints)} />
              </div>
            </section>

            <section className="panel admin-section-panel">
              <div className="admin-section-heading">
                <div><h2>会员与导入</h2><p className="muted">模拟订单收入与文件处理任务</p></div>
                <span className="tag">{overview.platform.freeMonthlyInterviews} / {overview.platform.memberMonthlyInterviews} 次额度</span>
              </div>
              <div className="admin-metric-grid">
                <Metric label="累计模拟收入" value={formatMoney(overview.membership.paidRevenueFen)} note={`本月 ${formatMoney(overview.membership.paidRevenueThisMonthFen)}`} />
                <Metric label="已支付订单" value={formatNumber(overview.membership.paidOrders)} note={`待支付 ${formatNumber(overview.membership.pendingOrders)}`} />
                <Metric label="导入任务" value={formatNumber(overview.imports.total)} note={`处理中 ${formatNumber(overview.imports.processing)}`} />
                <Metric label="导入成功" value={formatNumber(overview.imports.success + overview.imports.partialSuccess)} note={`失败 ${formatNumber(overview.imports.failed)}`} />
              </div>
            </section>
          </div>

          <section className="panel admin-section-panel">
            <div className="admin-section-heading">
              <div>
                <h2>最近管理员操作</h2>
                <p className="muted">今日 {formatNumber(overview.audit.today)} 条 · 本月 {formatNumber(overview.audit.thisMonth)} 条 · 累计 {formatNumber(overview.audit.total)} 条</p>
              </div>
              <Link className="button" to="/admin/audit-logs">全部日志</Link>
            </div>
            <div className="user-table-wrap">
              <table className="user-table operation-table">
                <thead><tr><th>操作</th><th>管理员</th><th>资源</th><th>结果</th><th>时间</th></tr></thead>
                <tbody>
                  {overview.recentOperations.map((item) => (
                    <tr key={item.id}>
                      <td><strong>{item.description}</strong><div className="operation-path">{item.requestMethod} {item.requestPath}</div></td>
                      <td>{item.adminAccount}</td>
                      <td><span className="tag">{ACTION_LABELS[item.action]}</span><div className="operation-path">{item.resourceType}{item.resourceId ? ` #${item.resourceId}` : ''}</div></td>
                      <td><span className={`status-pill ${item.resultStatus === 'SUCCESS' ? 'enabled' : 'failed'}`}>{item.resultStatus === 'SUCCESS' ? '成功' : '失败'}</span></td>
                      <td className="user-created">{formatDateTime(item.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {overview.recentOperations.length === 0 && <p className="user-empty">暂无管理员操作记录</p>}
            </div>
          </section>
        </>
      )}
    </section>
  )
}
