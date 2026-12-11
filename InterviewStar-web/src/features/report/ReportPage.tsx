import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import ReactMarkdown from 'react-markdown'
import { deleteInterview, getInterviewReport } from '../../api/reports'
import type { InterviewReport } from '../../api/reports'

export function ReportPage() {
  const { id } = useParams()
  const interviewId = Number(id)
  const navigate = useNavigate()
  const [report, setReport] = useState<InterviewReport | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    void getInterviewReport(interviewId).then(setReport).catch((reason) => setError(reason.message))
  }, [interviewId])

  async function remove() {
    if (!window.confirm('确认删除本次面试、回答和报告？此操作不可恢复。')) return
    await deleteInterview(interviewId)
    navigate('/banks')
  }

  if (!report) return <p className={error ? 'form-error' : 'muted'}>{error || '报告加载中…'}</p>
  const plan = report.reviewPlan

  return (
    <section className="stack">
      <div className="page-heading">
        <div><h1>当次面试报告</h1><p className="muted">{report.createdAt}</p></div>
        <div className="card-actions"><Link className="button" to={`/interviews/${interviewId}`}>返回面试房间</Link><button className="button danger" onClick={remove}>删除本次面试</button></div>
      </div>
      <div className="report-score"><strong>整体评分：{report.overallScore}</strong><span>{report.overallLevel || '暂无等级'}</span></div>
      <div className="report-grid">
        <article className="panel"><h2>优势</h2>{report.strengths?.length ? <ul>{report.strengths.map((item) => <li key={item}>{item}</li>)}</ul> : <p className="muted">暂无</p>}</article>
        <article className="panel"><h2>待提升</h2>{report.weaknesses?.length ? <ul>{report.weaknesses.map((item) => <li key={item}>{item}</li>)}</ul> : <p className="muted">暂无</p>}</article>
      </div>
      {report.report?.summary && <article className="panel"><h2>综合评语</h2><ReactMarkdown>{report.report.summary}</ReactMarkdown></article>}
      <article className="panel">
        <h2>复习计划</h2>
        {plan?.study_plan?.length ? plan.study_plan.map((item) => <div className="study-item" key={item.topic}>
          <h3>{item.topic}</h3><p>{item.objective}</p><p className="muted">预计 {item.time_estimate || '待定'}</p>
          <ul>{item.actions?.map((action) => <li key={action}>{action}</li>)}</ul>
        </div>) : <p className="muted">暂无复习计划</p>}
      </article>
      {plan?.resources && plan.resources.length > 0 && <article className="panel">
        <h2>推荐资源</h2>
        <ul>{plan.resources.map((resource) => <li key={resource.title}>
          {resource.url ? <a href={resource.url} target="_blank" rel="noreferrer">{resource.title}</a> : resource.title}
          {resource.desc ? ` — ${resource.desc}` : ''}
        </li>)}</ul>
      </article>}
    </section>
  )
}
