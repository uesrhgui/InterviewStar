import { useInterviewStore } from './interviewStore'

const stages = [
  { key: 'jd_analysis', label: 'JD 分析' },
  { key: 'resume_match', label: '简历匹配' },
  { key: 'rag_retrieval', label: '题库检索' },
  { key: 'question_plan', label: '出题规划' },
  { key: 'question_assemble', label: '题目生成' },
  { key: 'interview', label: '模拟面试' },
  { key: 'evaluation', label: '评估报告' },
  { key: 'review_plan', label: '复习计划' },
]

export function InterviewStageProgress() {
  const stage = useInterviewStore((state) => state.stage)
  const message = useInterviewStore((state) => state.stageMessage)
  const current = useInterviewStore((state) => state.progressCurrent)
  const total = useInterviewStore((state) => state.progressTotal)
  const questionNum = useInterviewStore((state) => state.questionNum)
  const questionTotal = useInterviewStore((state) => state.questionTotal)

  if (!stage) return null
  const activeIndex = stages.findIndex((item) => stage.startsWith(item.key)
    || (stage === 'rag_degraded' && item.key === 'rag_retrieval'))
  const finished = stage === 'completed'
  const percent = total > 0 ? Math.min(100, Math.round((current / total) * 100)) : 0
  const showAssemblyProgress = stage === 'question_assemble' && total > 0

  return (
    <section className="stage-progress" aria-label="面试进度">
      <div className="stage-tabs">
        {stages.map((item, index) => (
          <span key={item.key} className={finished || index < activeIndex ? 'done' : index === activeIndex ? 'active' : ''}>
            {item.label}
          </span>
        ))}
      </div>
      <div className="progress-track">
        <div className={total > 0 ? 'progress-value' : 'progress-value indeterminate'} style={{ width: total > 0 ? `${percent}%` : undefined }} />
      </div>
      <div className="progress-detail">
        <span>{message}</span>
        {showAssemblyProgress && <strong>已完成 {current}/{total}，剩余 {Math.max(0, total - current)} 个方向</strong>}
        {stage === 'interview' && questionTotal > 0 && <strong>第 {questionNum}/{questionTotal} 题</strong>}
      </div>
    </section>
  )
}
