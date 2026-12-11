import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  exportInterviewMarkdown,
  getInterviewQuestions,
  listInterviewHistory,
  type InterviewHistoryItem,
  type InterviewHistoryParams,
  type InterviewQuestionSnapshot,
} from '../../api/interviews'
import { deleteInterview, getInterviewReport, type InterviewReport } from '../../api/reports'

function dayStart(value: Date) {
  return new Date(value.getFullYear(), value.getMonth(), value.getDate()).getTime()
}

function groupLabel(createdAt: string) {
  const created = new Date(createdAt)
  const today = dayStart(new Date())
  const createdDay = dayStart(created)
  const dayDiff = Math.round((today - createdDay) / 86_400_000)
  if (dayDiff <= 0) return '今天'
  if (dayDiff === 1) return '昨天'
  if (dayDiff <= 7) return '7 天内'
  return '更早'
}

function statusLabel(status: string) {
  return ({
    COMPLETED: '已完成',
    TERMINATED: '已终止',
    INTERRUPTED: '已中断',
    FAILED: '失败',
    EVALUATING: '评估中',
    INTERVIEWING: '面试中',
    PLANNING: '规划中',
    INIT: '待开始',
  } as Record<string, string>)[status] || status
}

export function InterviewHistoryPage() {
  const [items, setItems] = useState<InterviewHistoryItem[]>([])
  const [filters, setFilters] = useState<InterviewHistoryParams>({ page: 1, size: 50 })
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [selected, setSelected] = useState<InterviewHistoryItem | null>(null)
  const [report, setReport] = useState<InterviewReport | null>(null)
  const [questions, setQuestions] = useState<InterviewQuestionSnapshot[]>([])

  async function load(next: InterviewHistoryParams = filters) {
    setLoading(true)
    setError('')
    try {
      const page = await listInterviewHistory(next)
      setItems(page.records)
      setFilters(next)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '历史记录加载失败')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { void load() }, [])

  async function open(item: InterviewHistoryItem) {
    setSelected(item)
    setReport(null)
    setQuestions([])
    try {
      const [view, snapshots] = await Promise.all([
        getInterviewReport(item.id),
        getInterviewQuestions(item.id),
      ])
      setReport(view)
      setQuestions(snapshots)
    } catch (reason) {
      setError((reason as { status?: number })?.status === 404
        ? '该面试尚无报告，可能已中断或未完成答题'
        : reason instanceof Error ? reason.message : '详情加载失败')
    }
  }

  async function remove(item: InterviewHistoryItem) {
    if (!window.confirm('确认删除本次面试、回答和报告？此操作不可恢复。')) return
    await deleteInterview(item.id)
    setSelected(null)
    setReport(null)
    setQuestions([])
    await load()
  }

  async function exportItem(item: InterviewHistoryItem) {
    const blob = await exportInterviewMarkdown(item.id)
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = `interview-report-${item.id}.md`
    anchor.click()
    URL.revokeObjectURL(url)
  }

  const groups = useMemo(() => {
    const order = ['今天', '昨天', '7 天内', '更早']
    const grouped = new Map<string, InterviewHistoryItem[]>()
    items.forEach((item) => {
      const label = groupLabel(item.createdAt)
      grouped.set(label, [...(grouped.get(label) || []), item])
    })
    return order.filter((label) => grouped.has(label))
      .map((label) => ({ label, items: grouped.get(label)! }))
  }, [items])

  return (
    <section className="history-layout">
      <aside className="history-sidebar">
        <form className="history-filters" onSubmit={(event) => { event.preventDefault(); void load(filters) }}>
          <label>岗位筛选
            <input value={filters.position || ''} placeholder="岗位关键词"
              onChange={(event) => setFilters({ ...filters, position: event.target.value })} />
          </label>
          <label>状态筛选
            <select value={filters.status || ''}
              onChange={(event) => setFilters({ ...filters, status: event.target.value || undefined })}>
              <option value="">全部</option>
              <option value="COMPLETED">已完成</option>
              <option value="TERMINATED">已终止</option>
              <option value="INTERRUPTED">已中断</option>
              <option value="FAILED">失败</option>
            </select>
          </label>
          <div className="form-grid history-date-range">
            <label>开始日期
              <input type="date" value={filters.startDate || ''}
                onChange={(event) => setFilters({ ...filters, startDate: event.target.value || undefined })} />
            </label>
            <label>结束日期
              <input type="date" value={filters.endDate || ''}
                onChange={(event) => setFilters({ ...filters, endDate: event.target.value || undefined })} />
            </label>
          </div>
          <button className="button primary" type="submit">筛选</button>
        </form>

        <Link className="button primary history-new" to="/interviews/new">开始新面试</Link>
        {loading && <p className="muted">加载中…</p>}
        {error && <p className="form-error">{error}</p>}
        {!loading && items.length === 0 && <p className="muted">还没有面试记录</p>}
        {groups.map((group) => (
          <div className="history-group" key={group.label}>
            <span className="history-group-label">{group.label}</span>
            {group.items.map((item) => (
              <button key={item.id}
                className={`history-item ${selected?.id === item.id ? 'active' : ''}`}
                onClick={() => void open(item)}>
                <span className="history-item-title">{item.position || '未识别岗位'}</span>
                <span className="history-item-meta">
                  {statusLabel(item.status)}
                  {item.overallScore !== undefined ? ` · ${item.overallScore} 分` : ''}
                </span>
              </button>
            ))}
          </div>
        ))}
      </aside>

      <main className="history-detail">
        {!selected && (
          <div className="panel history-empty">
            <p className="muted">从左侧选择一条面试记录查看报告和逐题快照。</p>
            {!loading && items.length === 0 && (
              <p className="muted">还没有历史面试；完成一场 AI 面试后会自动出现在这里。</p>
            )}
          </div>
        )}
        {selected && (
          <>
            <div className="page-heading">
              <div>
                <h1>{selected.position || '未识别岗位'}</h1>
                <p className="muted">{statusLabel(selected.status)} · {new Date(selected.createdAt).toLocaleString()}</p>
              </div>
              <div className="card-actions">
                {selected.overallScore !== undefined && <span className="tag">总分 {selected.overallScore}</span>}
                <button className="button" onClick={() => void exportItem(selected)}>导出 Markdown</button>
                <button className="button danger" onClick={() => void remove(selected)}>删除本次面试</button>
              </div>
            </div>

            {report && (
              <>
                <div className="history-score">整体评分：{report.overallScore}<span>{report.overallLevel || ''}</span></div>
                <div className="report-grid">
                  <article className="panel"><h2>优势</h2>
                    {report.strengths?.length ? <ul>{report.strengths.map((item) => <li key={item}>{item}</li>)}</ul> : <p className="muted">暂无</p>}
                  </article>
                  <article className="panel"><h2>待提升</h2>
                    {report.weaknesses?.length ? <ul>{report.weaknesses.map((item) => <li key={item}>{item}</li>)}</ul> : <p className="muted">暂无</p>}
                  </article>
                </div>
                {report.report?.summary && <article className="panel"><h2>综合评语</h2><p>{report.report.summary}</p></article>}
                {report.reviewPlan?.study_plan?.length ? (
                  <article className="panel"><h2>复习计划</h2>
                    {report.reviewPlan.study_plan.map((item) => (
                      <div className="study-item" key={item.topic}>
                        <h3>{item.topic}</h3><p>{item.objective}</p>
                        <p className="muted">预计 {item.time_estimate || '待定'}</p>
                      </div>
                    ))}
                  </article>
                ) : null}
              </>
            )}

            <article className="panel">
              <h2>逐题快照（{questions.length}）</h2>
              {questions.length === 0 && <p className="muted">暂无题目快照</p>}
              {questions.map((question) => (
                <div className="history-question" key={question.id}>
                  <div className="history-question-head">
                    <span className="tag">第 {question.questionNo} 题</span>
                    <span className="tag">{question.scoreStatus === 'SCORED' ? `${question.score} 分` : question.scoreStatus}</span>
                  </div>
                  <p className="question-content">{question.questionSnapshot}</p>
                  {question.feedback && <p className="muted">点评：{question.feedback}</p>}
                </div>
              ))}
            </article>
          </>
        )}
      </main>
    </section>
  )
}
