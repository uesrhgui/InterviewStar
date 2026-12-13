import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it } from 'vitest'
import { AppLayout } from '../components/AppLayout'

describe('顶部导航选中态', () => {
  afterEach(cleanup)

  it('AI 面试页面不会同时选中历史记录', () => {
    render(
      <MemoryRouter initialEntries={['/interviews/new']}>
        <AppLayout />
      </MemoryRouter>,
    )

    expect(screen.getByRole('link', { name: 'AI 面试' })).toHaveClass('active')
    expect(screen.getByRole('link', { name: '历史记录' })).not.toHaveClass('active')
  })

  it('历史记录页只选中历史记录', () => {
    render(
      <MemoryRouter initialEntries={['/interviews']}>
        <AppLayout />
      </MemoryRouter>,
    )

    expect(screen.getByRole('link', { name: '历史记录' })).toHaveClass('active')
    expect(screen.getByRole('link', { name: 'AI 面试' })).not.toHaveClass('active')
  })
})
