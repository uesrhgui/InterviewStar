import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { getQuestion } from '../../api/questions'
import { signIn } from '../../api/platformAuth'
import type { Question } from '../../api/types'

export function QuestionPracticePage() {
  const { id } = useParams()
  const [question, setQuestion] = useState<Question | null>(null)
  const [showAnswer, setShowAnswer] = useState(false)
  const [message, setMessage] = useState('')

  useEffect(() => {
    if (id) void getQuestion(Number(id)).then(setQuestion).catch((reason) => setMessage(reason.message))
  }, [id])

  if (!question) return <p className="muted">{message || '题目加载中…'}</p>
  return (
    <article className="panel reading-panel">
      <div className="page-heading"><h1>{question.title}</h1><button className="button" onClick={() => void signIn()}>签到</button></div>
      <p className="question-content">{question.content}</p>
      <div className="tag-row"><span className="tag">{question.questionType}</span><span className="tag">{question.difficulty}</span></div>
      <button className="button primary" onClick={() => setShowAnswer(!showAnswer)}>{showAnswer ? '收起参考答案' : '查看参考答案'}</button>
      {showAnswer && <div className="answer-box">{question.answer || '本题暂无原文参考答案'}</div>}
    </article>
  )
}
