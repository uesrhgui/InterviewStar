import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { InterviewSetup } from '../features/interview/InterviewSetup'
import { createInterview } from '../api/interviews'
import { listBanks } from '../api/questions'

vi.mock('../api/interviews', () => ({ createInterview: vi.fn() }))
vi.mock('../api/questions', () => ({ listBanks: vi.fn() }))

describe('面试 JD 与简历输入', () => {
  beforeEach(() => {
    vi.mocked(listBanks).mockResolvedValue({ records: [], total: 0, current: 1, size: 20 })
    vi.mocked(createInterview).mockResolvedValue(11)
  })

  it('保留 PDF/Word 文件输入并以旧 FILE 协议提交', async () => {
    const { container } = render(<MemoryRouter><InterviewSetup /></MemoryRouter>)
    const fileInputs = container.querySelectorAll('input[type="file"]')
    expect(fileInputs).toHaveLength(2)

    const jdFile = new File(['JD 原文'], 'jd.pdf', { type: 'application/pdf' })
    fireEvent.change(fileInputs[0], { target: { files: [jdFile] } })
    expect(await screen.findByText('jd.pdf')).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('个人简历'), { target: { value: '简历文本' } })
    fireEvent.click(screen.getByRole('button', { name: '创建并进入面试' }))

    await waitFor(() => expect(createInterview).toHaveBeenCalled())
    const payload = vi.mocked(createInterview).mock.calls[0][0]
    expect(payload.jd.startsWith('[FILE:jd.pdf]')).toBe(true)
    expect(payload.resume).toBe('简历文本')
  })
})
