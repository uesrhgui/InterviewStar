import type { ScoreEvent } from './interviewStore'

export function ScoreCard({ score }: { score: ScoreEvent }) {
  return (
    <div className="score-card">
      <strong>得分：{score.score}</strong>
      <p>{score.feedback}</p>
      {score.hit.length > 0 && <p className="success-text">命中：{score.hit.join('、')}</p>}
      {score.missed.length > 0 && <p className="form-error">遗漏：{score.missed.join('、')}</p>}
    </div>
  )
}
