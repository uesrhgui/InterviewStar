import { useEffect, useState } from 'react'
import { listAdminOperationLogs } from '../../api/admin'
import type { AdminOperationLog, AdminOperationLogQuery } from '../../api/types'

const ACTION_LABELS: Record<AdminOperationLog['action'], string> = {
  CREATE: '新增',
  UPDATE: '更新',
  DELETE: '删除',
  IMPORT: '导入',
}

const RESOURCE_LABELS: Record<string, string> = {
  USER: '用户',
  QUESTION_BANK: '题库',
  QUESTION: '题目',
  QUESTION_BANK_QUESTION: '题库关系',
}

function formatDateTime(value: string) {
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }).format(new Date(value))
}

type FilterState = {
  keyword: string
  adminAccount: string
  action: string
  resourceType: string
  resultStatus: string
  startDate: string
  endDate: string
}

const EMPTY_FILTERS: FilterState = {
  keyword: '',
  adminAccount: '',
  action: '',
  resourceType: '',
  resultStatus: '',
  startDate: '',
  endDate: '',
}

export function AdminOperationLogsPage() {
  const [rows, setRows] = useState<AdminOperationLog[]>([])
  const [total, setTotal] = useState(0)
  const [draft, setDraft] = useState<FilterState>(EMPTY_FILTERS)
  const [query, setQuery] = useState<AdminOperationLogQuery>({ current: 1, pageSize: 20 })
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    listAdminOperationLogs(query)
      .then((page) => {
        if (!active) return
        setRows(page.records)
        setTotal(page.total)
        setError('')
      })
      .catch((reason: unknown) => {
        if (active) setError(reason instanceof Error ? reason.message : '操作日志加载失败')
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => { active = false }
  }, [query])

  function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setLoading(true)
    setError('')
    setQuery({
      current: 1,
      pageSize: query.pageSize,
      keyword: draft.keyword.trim() || undefined,
      adminAccount: draft.adminAccount.trim() || undefined,
      action: draft.action || undefined,
      resourceType: draft.resourceType || undefined,
      resultStatus: draft.resultStatus || undefined,
      startDate: draft.startDate || undefined,
      endDate: draft.endDate || undefined,
    })
  }

  function reset() {
    setLoading(true)
    setError('')
    setDraft(EMPTY_FILTERS)
    setQuery({ current: 1, pageSize: query.pageSize })
  }

  function changePage(nextPage: number) {
    setLoading(true)
    setError('')
    setQuery({ ...query, current: nextPage })
  }

  const pageCount = Math.max(1, Math.ceil(total / query.pageSize))

  return (
    <section className="stack admin-operation-page">
      <div className="page-heading">
        <div>
          <p className="membership-eyebrow">AUDIT TRAIL</p>
          <h1>管理员操作日志</h1>
          <p className="muted">记录管理员对用户、题库、题目和导入任务的成功与失败操作。</p>
        </div>
        <button className="button" disabled={loading} onClick={() => {
          setLoading(true)
          setError('')
          setQuery({ ...query })
        }}>{loading ? '加载中…' : '刷新日志'}</button>
      </div>

      <form className="panel operation-filter-panel" onSubmit={submit}>
        <div className="operation-filter-grid">
          <label>关键词<input value={draft.keyword} onChange={(event) => setDraft({ ...draft, keyword: event.target.value })} placeholder="操作描述、路径或 traceId" /></label>
          <label>管理员<input value={draft.adminAccount} onChange={(event) => setDraft({ ...draft, adminAccount: event.target.value })} placeholder="管理员账号" /></label>
          <label>操作类型<select value={draft.action} onChange={(event) => setDraft({ ...draft, action: event.target.value })}>
            <option value="">全部操作</option>
            <option value="CREATE">新增</option>
            <option value="UPDATE">更新</option>
            <option value="DELETE">删除</option>
            <option value="IMPORT">导入</option>
          </select></label>
          <label>资源类型<select value={draft.resourceType} onChange={(event) => setDraft({ ...draft, resourceType: event.target.value })}>
            <option value="">全部资源</option>
            <option value="USER">用户</option>
            <option value="QUESTION_BANK">题库</option>
            <option value="QUESTION">题目</option>
            <option value="QUESTION_BANK_QUESTION">题库关系</option>
          </select></label>
          <label>执行结果<select value={draft.resultStatus} onChange={(event) => setDraft({ ...draft, resultStatus: event.target.value })}>
            <option value="">全部结果</option>
            <option value="SUCCESS">成功</option>
            <option value="FAILED">失败</option>
          </select></label>
          <label>开始日期<input type="date" value={draft.startDate} onChange={(event) => setDraft({ ...draft, startDate: event.target.value })} /></label>
          <label>结束日期<input type="date" value={draft.endDate} onChange={(event) => setDraft({ ...draft, endDate: event.target.value })} /></label>
        </div>
        <div className="operation-filter-actions">
          <button className="button primary" disabled={loading}>查询日志</button>
          <button className="button" type="button" onClick={reset} disabled={loading}>清空条件</button>
        </div>
      </form>

      {error && <p className="form-error">{error}</p>}
      <section className="panel user-management-panel">
        <div className="user-table-meta">
          <span>共 {total} 条操作记录</span>
          <span>第 {query.current} / {pageCount} 页</span>
        </div>
        {loading ? <p className="muted">操作日志加载中…</p> : (
          <>
            <div className="user-table-wrap">
              <table className="user-table operation-table">
                <thead>
                  <tr><th>操作时间</th><th>管理员</th><th>操作</th><th>资源</th><th>结果</th><th>耗时</th><th>来源</th></tr>
                </thead>
                <tbody>
                  {rows.map((row) => (
                    <tr key={row.id}>
                      <td className="user-created">{formatDateTime(row.createdAt)}</td>
                      <td><strong>{row.adminAccount}</strong><div className="operation-path">#{row.adminId}</div></td>
                      <td><strong>{row.description}</strong><div className="operation-path">{ACTION_LABELS[row.action]}</div></td>
                      <td><span className="tag">{RESOURCE_LABELS[row.resourceType] || row.resourceType}</span><div className="operation-path">{row.resourceId ? `#${row.resourceId}` : row.requestMethod + ' ' + row.requestPath}</div></td>
                      <td><span className={`status-pill ${row.resultStatus === 'SUCCESS' ? 'enabled' : 'failed'}`}>{row.resultStatus === 'SUCCESS' ? '成功' : '失败'}</span>{row.errorMessage && <div className="operation-error">{row.errorMessage}</div>}</td>
                      <td className="user-created">{row.durationMs} ms</td>
                      <td className="operation-source"><span>{row.ipAddress || '未知 IP'}</span><span>{row.traceId || '无 traceId'}</span></td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {rows.length === 0 && <p className="user-empty">没有符合条件的管理员操作记录</p>}
            </div>
            <div className="user-pagination">
              <button className="button" disabled={loading || query.current <= 1} onClick={() => changePage(query.current - 1)}>上一页</button>
              <button className="button" disabled={loading || query.current >= pageCount} onClick={() => changePage(query.current + 1)}>下一页</button>
            </div>
          </>
        )}
      </section>
    </section>
  )
}
