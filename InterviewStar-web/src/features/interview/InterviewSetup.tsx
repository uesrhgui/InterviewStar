import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { createInterview } from '../../api/interviews'
import { listBanks } from '../../api/questions'
import { getMembershipStatus } from '../../api/membership'
import type { MembershipStatus, QuestionBank } from '../../api/types'
import { FileUpload } from '../../components/FileUpload'

export function InterviewSetup() {
  const navigate = useNavigate()
  const [jd, setJd] = useState('')
  const [resume, setResume] = useState('')
  const [jdFile, setJdFile] = useState('')
  const [resumeFile, setResumeFile] = useState('')
  const [banks, setBanks] = useState<QuestionBank[]>([])
  const [selected, setSelected] = useState<number[]>([])
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [membership, setMembership] = useState<MembershipStatus | null>(null)

  useEffect(() => {
    Promise.all([listBanks('OFFICIAL'), listBanks('MINE'), getMembershipStatus()])
      .then(([official, mine, status]) => {
        setBanks([...official.records, ...mine.records])
        setMembership(status)
      })
      .catch((reason) => setError(reason.message))
  }, [])

  function toggle(id: number) {
    if (banks.some((bank) => bank.id === id && bank.accessible === false)) return
    setSelected((current) => current.includes(id) ? current.filter((value) => value !== id) : [...current, id])
  }

  async function submit() {
    const jdInput = jdFile || jd
    const resumeInput = resumeFile || resume
    if (!jdInput.trim() || !resumeInput.trim()) {
      setError('JD 和简历不能为空，可粘贴文本或上传 PDF/DOCX 文件')
      return
    }
    setLoading(true)
    try {
      const id = await createInterview({ jd: jdInput, resume: resumeInput, selectedBankIds: selected })
      navigate(`/interviews/${id}`)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '创建面试失败')
      void getMembershipStatus().then(setMembership).catch(() => undefined)
    } finally {
      setLoading(false)
    }
  }

  return (
    <section className="stack">
      <div className="page-heading"><h1>开始 AI 模拟面试</h1><p className="muted">JD 和简历仅用于本次分析，题库范围只能选择官方或本人题库。</p></div>
      <div className="form-grid">
        <div className="stack">
          <label>目标 JD<textarea value={jd} onChange={(event) => setJd(event.target.value)} placeholder="粘贴岗位职责与要求" /></label>
          <FileUpload label="上传 JD：PDF / DOCX / TXT / MD" accept=".pdf,.docx,.txt,.md"
            onFileLoaded={(name, base64) => setJdFile(`[FILE:${name}]${base64}`)} />
        </div>
        <div className="stack">
          <label>个人简历<textarea value={resume} onChange={(event) => setResume(event.target.value)} placeholder="粘贴项目经历与技能" /></label>
          <FileUpload label="上传简历：PDF / DOCX / TXT / MD" accept=".pdf,.docx,.txt,.md"
            onFileLoaded={(name, base64) => setResumeFile(`[FILE:${name}]${base64}`)} />
        </div>
      </div>
      <fieldset className="panel">
        <legend>可选题库范围（不选表示全部可见题库）</legend>
        <div className="tag-row">
          {banks.map((bank) => {
            const locked = bank.accessible === false
            return (
              <label className={`bank-option ${locked ? 'locked' : ''}`} key={bank.id}>
                <input
                  type="checkbox"
                  checked={!locked && selected.includes(bank.id)}
                  disabled={locked}
                  onChange={() => toggle(bank.id)}
                />
                <span>{bank.title}</span>
                {locked && <span className="tag member-tag">会员专享</span>}
              </label>
            )
          })}
        </div>
      </fieldset>
      {membership && (
        <div className={`quota-banner ${!membership.unlimited && membership.monthlyInterviewRemaining === 0 ? 'locked' : ''}`}>
          <div>
            <strong>{membership.unlimited ? '管理员面试额度不限' : `本月剩余 ${membership.monthlyInterviewRemaining} 次`}</strong>
            <span>{membership.unlimited
              ? '创建面试不消耗会员月度额度'
              : `普通用户每月 1 次，会员每月 3 次；本月已使用 ${membership.monthlyInterviewUsed} 次`}</span>
          </div>
          {!membership.unlimited && membership.monthlyInterviewRemaining === 0 && (
            <button className="button" onClick={() => navigate('/membership')}>开通会员</button>
          )}
          {!membership.unlimited && membership.monthlyInterviewRemaining > 0 && !membership.memberActive && (
            <button className="text-button" onClick={() => navigate('/membership')}>升级会员</button>
          )}
        </div>
      )}
      {error && <p className="form-error">{error}</p>}
      <button
        className="button primary"
        disabled={loading || Boolean(membership && !membership.unlimited && membership.monthlyInterviewRemaining <= 0)}
        onClick={submit}
      >
        {loading ? '创建中…' : '创建并进入面试'}
      </button>
    </section>
  )
}
