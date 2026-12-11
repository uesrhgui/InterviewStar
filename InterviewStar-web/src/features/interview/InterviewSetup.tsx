import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { createInterview } from '../../api/interviews'
import { listBanks } from '../../api/questions'
import type { QuestionBank } from '../../api/types'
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

  useEffect(() => {
    Promise.all([listBanks('OFFICIAL'), listBanks('MINE')])
      .then(([official, mine]) => setBanks([...official.records, ...mine.records]))
      .catch((reason) => setError(reason.message))
  }, [])

  function toggle(id: number) {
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
          {banks.map((bank) => <label className="bank-option" key={bank.id}>
            <input type="checkbox" checked={selected.includes(bank.id)} onChange={() => toggle(bank.id)} />
            {bank.title}
          </label>)}
        </div>
      </fieldset>
      {error && <p className="form-error">{error}</p>}
      <button className="button primary" disabled={loading} onClick={submit}>{loading ? '创建中…' : '创建并进入面试'}</button>
    </section>
  )
}
