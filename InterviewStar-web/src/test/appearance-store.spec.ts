import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAppearanceStore } from '@/stores/appearance'

describe('stores/appearance', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  it('同步明暗主题、玻璃材质与动效属性到 html 根节点并持久化', async () => {
    const store = useAppearanceStore()

    expect(store.theme).toBe('light')
    expect(store.finish).toBe('hybrid')
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(document.documentElement.classList.contains('dark')).toBe(false)

    store.toggleTheme()
    store.setFinish('clear')
    store.setReducedMotion(true)

    expect(store.isDark).toBe(true)
    expect(store.cardBlur).toBe(2)
    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(document.documentElement.dataset.finish).toBe('clear')
    expect(document.documentElement.dataset.reducedMotion).toBe('true')
    expect(document.documentElement.classList.contains('dark')).toBe(true)

    const saved = JSON.parse(localStorage.getItem('is_appearance_v1') || '{}')
    expect(saved).toMatchObject({
      theme: 'dark',
      finish: 'clear',
      reducedMotion: true,
    })
  })

  it('切换明暗主题时主动向全部 data-glass-host 派发 glass-refresh 快照刷新事件', () => {
    const host = document.createElement('div')
    host.setAttribute('data-glass-host', '')
    document.body.appendChild(host)

    let refreshCount = 0
    host.addEventListener('glass-refresh', () => {
      refreshCount += 1
    })

    const store = useAppearanceStore()
    store.toggleTheme()

    expect(refreshCount).toBeGreaterThanOrEqual(1)
    host.remove()
  })
})
