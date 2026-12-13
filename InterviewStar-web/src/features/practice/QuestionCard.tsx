import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { getQuestion } from '../../api/questions'
import { signIn } from '../../api/platformAuth'
import { ApiError } from '../../api/client'
import type { Question } from '../../api/types'

export function QuestionPracticePage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [question, setQuestion] = useState<Question | null>(null)
  const [showAnswer, setShowAnswer] = useState(false)
  const [message, setMessage] = useState('')
  const [membershipRequired, setMembershipRequired] = useState(false)

  useEffect(() => {
    if (id) {
      void getQuestion(Number(id))
        .then(setQuestion)
        .catch((reason) => {
          if (reason instanceof ApiError && reason.code === 40301) setMembershipRequired(true)
          setMessage(reason.message)
        })
    }
  }, [id])

  if (membershipRequired) {
    return (
      <div className="panel member-lock-panel">
        <span className="tag member-tag">会员专享题目</span>
        <h1>开通会员后查看题目与参考答案</h1>
        <p className="muted">{message}</p>
        <button className="button primary" onClick={() => navigate('/membership')}>前往会员中心</button>
      </div>
    )
  }

  if (!question) return <p className="muted">{message || '题目加载中…'}</p>
  return (
    <article className="panel reading-panel">
      <div className="page-heading"><h1>{question.title}</h1><button className="button" onClick={() => void signIn()}>签到</button></div>
      <p className="question-content">{question.content || ''}</p>
      <div className="tag-row">
        <span className="tag">{question.questionType}</span>
        <span className="tag">{question.difficulty}</span>
        {question.memberOnly && <span className="tag member-tag">会员专享</span>}
      </div>
      <button className="button primary" onClick={() => setShowAnswer(!showAnswer)}>{showAnswer ? '收起参考答案' : '查看参考答案'}</button>
      {showAnswer && <div className="answer-box">{question.answer || '本题暂无原文参考答案'}</div>}
    </article>
  )
}
