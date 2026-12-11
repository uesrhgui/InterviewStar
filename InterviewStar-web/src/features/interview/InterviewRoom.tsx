import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ReportCard } from '../../components/ReportCard'
import { ReviewPlanCard } from '../../components/ReviewPlanCard'
import { ScoreCard } from './ScoreCard'
import { InterviewStageProgress } from './InterviewStageProgress'
import { useInterviewSocket } from './useInterviewSocket'
import { useInterviewStore } from './interviewStore'

export function InterviewRoom() {
  const { id } = useParams()
  const interviewId = Number(id)
  const { send, connect } = useInterviewSocket(interviewId)
  const state = useInterviewStore()
  const [answer, setAnswer] = useState('')
  const [connecting, setConnecting] = useState(false)

  function submit() {
    if (!answer.trim()) return
    send({ type: 'answer', content: answer })
    setAnswer('')
  }

  function terminate() {
    if (!state.connected) return
    send({ type: 'quit_interview' })
    useInterviewStore.getState().receive({ type: 'stage_change', stage: 'terminated', message: '终止请求已提交' })
    useInterviewStore.getState().receive({ type: 'interview_complete' })
  }

  async function reconnect() {
    setConnecting(true)
    try {
      await connect()
    } finally {
      setConnecting(false)
    }
  }

  return (
    <section className="interview-room">
      <InterviewStageProgress />
      <div className="page-heading">
        <div><h1>AI 面试房间</h1><p className="muted">{state.stageMessage || '正在建立安全连接…'}</p></div>
        <span className="tag">{state.connected ? '已连接' : '连接断开'}</span>
      </div>

      <div className="card-actions">
        {!state.connected && !state.complete && <button className="button" disabled={connecting} onClick={() => void reconnect()}>{connecting ? '重连中…' : '重新连接'}</button>}
        {!state.complete && <button className="button danger" disabled={!state.connected} onClick={terminate}>终止面试</button>}
        {state.complete && !state.reportReady && <Link className="button" to="/interviews/new">重新创建面试</Link>}
      </div>
      {state.degraded && <p className="notice warning">题库检索不可用，已降级为 LLM 出题，并会明确标记来源。</p>}
      {state.interrupted && <p className="form-error">断线超过重连窗口，面试已标记为中断，已产生的问答和评分仍保留。</p>}
      {state.error && <p className="form-error">{state.error}</p>}

      {state.question && <article className="panel question-stage">
        <span className="tag">第 {state.questionNum} 题</span>
        <h2>{state.question}</h2>
      </article>}

      {state.question && !state.complete && <div className="panel answer-editor">
        <label>
          你的回答
          <textarea value={answer} onChange={(event) => setAnswer(event.target.value)} placeholder="输入回答，或明确说明“不会”" />
        </label>
        <div className="card-actions">
          <button className="button primary" onClick={submit}>提交回答</button>
        </div>
      </div>}

      <div className="score-list">{state.scores.map((score, index) => <ScoreCard key={index} score={score} />)}</div>
      {state.reportReady && <p className="success-text">评估报告已生成</p>}
      {state.reviewReady && <p className="success-text">复习计划已生成</p>}
      {state.report && <ReportCard content={state.report} />}
      {state.reviewPlan && <ReviewPlanCard content={state.reviewPlan} />}
      {state.reportReady && <Link className="button primary" to={`/interviews/${interviewId}/report`}>查看完整报告</Link>}
    </section>
  )
}
