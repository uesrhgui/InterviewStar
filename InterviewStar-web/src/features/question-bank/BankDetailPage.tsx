import { useCallback, useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import {
  createQuestion, deleteBank, deleteQuestion, getBank, getImportTask, getQuestion,
  listBankQuestions, updateBank, updateQuestion, uploadQuestions,
} from '../../api/questions'
import { useAuthStore } from '../../auth/authStore'
import { ApiError } from '../../api/client'
import type { ImportTask, Question, QuestionBank } from '../../api/types'

const emptyForm = { title: '', content: '', answer: '', skills: '', memberOnly: false }

export function BankDetailPage() {
  const { id } = useParams()
  const bankId = Number(id)
  const navigate = useNavigate()
  const user = useAuthStore((state) => state.user)
  const [bank, setBank] = useState<QuestionBank | null>(null)
  const [questions, setQuestions] = useState<Question[]>([])
  const [selected, setSelected] = useState<Question | null>(null)
  const [form, setForm] = useState(emptyForm)
  const [editingId, setEditingId] = useState<number | null>(null)
  const [showBankEdit, setShowBankEdit] = useState(false)
  const [bankStatus, setBankStatus] = useState('READY')
  const [bankMemberOnly, setBankMemberOnly] = useState(false)
  const [file, setFile] = useState<File | null>(null)
  const [importTask, setImportTask] = useState<ImportTask | null>(null)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [membershipRequired, setMembershipRequired] = useState(false)

  const canEdit = Boolean(user?.userRole === 'ADMIN' || (bank?.ownerType === 'USER' && bank.ownerId === user?.id))
  const canMarkMember = Boolean(bank?.ownerType === 'SYSTEM' && user?.userRole === 'ADMIN')

  const load = useCallback(async () => {
    try {
      const [bankView, questionPage] = await Promise.all([getBank(bankId), listBankQuestions(bankId)])
      setBank(bankView)
      setBankStatus(bankView.status)
      setBankMemberOnly(Boolean(bankView.memberOnly))
      setQuestions(questionPage.records)
    } catch (reason) {
      if (reason instanceof ApiError && reason.code === 40301) setMembershipRequired(true)
      setError(reason instanceof Error ? reason.message : '题库加载失败')
    }
  }, [bankId])

  useEffect(() => { void load() }, [load])

  async function openQuestion(questionId: number) {
    const question = questions.find((item) => item.id === questionId)
    if (question?.accessible === false) {
      navigate('/membership')
      return
    }
    try {
      setSelected(await getQuestion(questionId))
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '题目加载失败')
    }
  }

  function beginEdit(question: Question) {
    setEditingId(question.id)
    setForm({
      title: question.title,
      content: question.content || '',
      answer: question.answer || '',
      skills: (question.skillList || []).join(','),
      memberOnly: Boolean(question.memberOnly),
    })
  }

  async function saveQuestion() {
    const payload = {
      title: form.title,
      content: form.content,
      answer: form.answer || undefined,
      questionType: 'BASIC',
      difficulty: 'MEDIUM',
      skillList: form.skills.split(/[,，]/).map((item) => item.trim()).filter(Boolean),
      memberOnly: canMarkMember ? form.memberOnly : undefined,
    }
    try {
      if (editingId) await updateQuestion(editingId, payload)
      else await createQuestion(bankId, payload, bank?.ownerType === 'SYSTEM')
      setForm(emptyForm)
      setEditingId(null)
      setNotice('题目已保存')
      await load()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '题目保存失败')
    }
  }

  async function removeQuestion(questionId: number) {
    if (!window.confirm('确认删除该题目及其全部题库关系？')) return
    await deleteQuestion(questionId)
    setSelected(null)
    await load()
  }

  async function saveBank() {
    if (!bank) return
    await updateBank(bankId, {
      status: bankStatus as QuestionBank['status'],
      memberOnly: canMarkMember ? bankMemberOnly : undefined,
    })
    setShowBankEdit(false)
    setNotice('题库状态已更新')
    await load()
  }

  async function removeBank() {
    if (!window.confirm('确认删除题库？仅属于该题库的个人题目会一并删除。')) return
    await deleteBank(bankId)
    navigate('/my/banks')
  }

  async function startImport() {
    if (!file) return
    try {
      const task = await uploadQuestions(bankId, file)
      setImportTask(task)
      void pollImport(task.id)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '上传失败')
    }
  }

  async function pollImport(taskId: number) {
    for (let attempt = 0; attempt < 120; attempt++) {
      await new Promise((resolve) => setTimeout(resolve, 1000))
      const task = await getImportTask(taskId)
      setImportTask(task)
      if (['SUCCESS', 'PARTIAL_SUCCESS', 'FAILED'].includes(task.status)) {
        await load()
        return
      }
    }
  }

  return (
    <section className="stack">
      <button className="text-button" onClick={() => navigate(-1)}>← 返回题库列表</button>
      {membershipRequired ? (
        <div className="panel member-lock-panel">
          <span className="tag member-tag">会员专享题库</span>
          <h1>开通会员后查看完整题库</h1>
          <p className="muted">普通用户仍可浏览题库摘要，会员题库内容不会在列表接口中提前返回。</p>
          <button className="button primary" onClick={() => navigate('/membership')}>前往会员中心</button>
        </div>
      ) : <>
      <div className="page-heading">
        <div>
          <h1>{bank?.title || '题库详情'}</h1>
          <p className="muted">{bank?.description}</p>
          {bank?.memberOnly && <span className="tag member-tag">会员专享</span>}
        </div>
        {canEdit && <div className="card-actions">
          <button className="button" onClick={() => setShowBankEdit(!showBankEdit)}>编辑题库</button>
          <button className="button danger" onClick={removeBank}>删除题库</button>
        </div>}
      </div>

      {showBankEdit && <div className="panel form-grid">
        <label>题库状态<select value={bankStatus} onChange={(event) => setBankStatus(event.target.value)}>
          <option value="DRAFT">DRAFT</option><option value="READY">READY</option><option value="DISABLED">DISABLED</option>
        </select></label>
        {canMarkMember && (
          <label className="member-toggle">
            <input type="checkbox" checked={bankMemberOnly} onChange={(event) => setBankMemberOnly(event.target.checked)} />
            设为会员专享题库
          </label>
        )}
        <button className="button primary" onClick={saveBank}>保存题库</button>
      </div>}

      {canEdit && <div className="panel stack">
        <h2>{editingId ? '编辑题目' : '新增题目'}</h2>
        <div className="form-grid">
          <label>标题<input value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} /></label>
          <label>技能（逗号分隔）<input value={form.skills} onChange={(event) => setForm({ ...form, skills: event.target.value })} /></label>
          {canMarkMember && (
            <label className="member-toggle">
              <input type="checkbox" checked={form.memberOnly} onChange={(event) => setForm({ ...form, memberOnly: event.target.checked })} />
              设为会员专享题目
            </label>
          )}
        </div>
        <label>题目内容<textarea value={form.content} onChange={(event) => setForm({ ...form, content: event.target.value })} /></label>
        <label>参考答案（可空）<textarea value={form.answer} onChange={(event) => setForm({ ...form, answer: event.target.value })} /></label>
        <div className="card-actions"><button className="button primary" onClick={saveQuestion}>保存题目</button>
          {editingId && <button className="button" onClick={() => { setEditingId(null); setForm(emptyForm) }}>取消编辑</button>}</div>
      </div>}

      {canEdit && <div className="panel import-row">
        <input type="file" accept=".pdf,.docx,.md,.txt" onChange={(event) => setFile(event.target.files?.[0] || null)} />
        <button className="button" onClick={startImport}>上传并 AI 解析</button>
        {importTask && <span className="muted">{importTask.status} · 成功 {importTask.successCount || 0} / 失败 {importTask.failedCount || 0}</span>}
      </div>}

      {error && <p className="form-error">{error}</p>}
      {notice && <p className="success-text">{notice}</p>}
      <div className="question-layout">
        <div className="panel question-list">
          <h2>题目（{questions.length}）</h2>
          {questions.map((question) => <article className="question-row" key={question.id}>
            <button className="card-title" onClick={() => openQuestion(question.id)}>{question.title}</button>
            <div className="card-actions">
              {question.memberOnly && <span className="tag member-tag">会员专享</span>}
              <button className="text-button" onClick={() => openQuestion(question.id)}>
                {question.accessible === false ? '会员解锁' : '查看答案'}
              </button>
              {canEdit && <button className="text-button" onClick={() => beginEdit(question)}>编辑题目</button>}
              {canEdit && <button className="text-button danger-text" onClick={() => removeQuestion(question.id)}>删除</button>}
            </div>
          </article>)}
          {questions.length === 0 && <p className="muted">暂无题目</p>}
        </div>
        {selected && <aside className="panel reading-panel">
          <h2>{selected.title}</h2><p className="question-content">{selected.content || ''}</p>
          <div className="answer-box">{selected.answer || '本题暂无原文参考答案'}</div>
        </aside>}
      </div>
      </>}
    </section>
  )
}
