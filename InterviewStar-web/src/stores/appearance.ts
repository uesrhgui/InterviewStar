import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { setGlassTempo } from '@thegw/liquidglass-vue'

export type ThemeMode = 'light' | 'dark'
export type GlassFinishPreset = 'hybrid' | 'clear' | 'frosted'

interface StoredAppearance {
  theme: ThemeMode
  finish: GlassFinishPreset
  reducedMotion: boolean
  quickTempo: boolean
}

const STORAGE_KEY = 'is_appearance_v1'
let sweepObserverInstalled = false
const refreshTimers: number[] = []

/**
 * 立即同步向所有 LiquidGlass 宿主派发一次重采与重测事件。
 */
export function dispatchGlassRefreshNow() {
  if (typeof document === 'undefined') return
  const hosts = document.querySelectorAll('[data-glass-host]')
  hosts.forEach((el) => {
    el.dispatchEvent(new Event('glass-refresh'))
    el.dispatchEvent(new Event('glass-measure'))
  })
}

/**
 * 通知页面上全部 LiquidGlass WebGL 宿主重新采集新主题下的背景快照与明暗色调（data-glass-tone），
 * 解决切换白天/黑夜或 sweepPage 扫幕结束后个别玻璃组件需鼠标移上去才刷新的问题。
 */
export function refreshAllGlassSurfaces() {
  if (typeof window === 'undefined' || typeof document === 'undefined') return

  while (refreshTimers.length) {
    const id = refreshTimers.pop()
    if (id !== undefined) window.clearTimeout(id)
  }

  dispatchGlassRefreshNow()

  if (typeof requestAnimationFrame === 'function') {
    requestAnimationFrame(() => {
      dispatchGlassRefreshNow()
    })
  }

  for (const delay of [80, 260, 560]) {
    refreshTimers.push(window.setTimeout(dispatchGlassRefreshNow, delay))
  }
}

function ensureSweepCompletionObserver() {
  if (sweepObserverInstalled || typeof document === 'undefined' || typeof MutationObserver === 'undefined') {
    return
  }
  sweepObserverInstalled = true
  let wasSweeping = document.documentElement.hasAttribute('data-sweep')
  const observer = new MutationObserver(() => {
    const nowSweeping = document.documentElement.hasAttribute('data-sweep')
    if (wasSweeping && !nowSweeping) {
      refreshAllGlassSurfaces()
    }
    wasSweeping = nowSweeping
  })
  observer.observe(document.documentElement, {
    attributes: true,
    attributeFilter: ['data-sweep'],
  })
}

function loadStoredAppearance(): StoredAppearance {
  const prefersDark =
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    Boolean(window.matchMedia('(prefers-color-scheme: dark)')?.matches)

  const prefersReduced =
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    Boolean(window.matchMedia('(prefers-reduced-motion: reduce)')?.matches)

  const fallback: StoredAppearance = {
    theme: prefersDark ? 'dark' : 'light',
    finish: 'hybrid',
    reducedMotion: prefersReduced,
    quickTempo: false,
  }

  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return fallback
    const parsed = JSON.parse(raw) as Partial<StoredAppearance>
    return {
      theme: parsed.theme === 'dark' || parsed.theme === 'light' ? parsed.theme : fallback.theme,
      finish:
        parsed.finish === 'hybrid' || parsed.finish === 'clear' || parsed.finish === 'frosted'
          ? parsed.finish
          : fallback.finish,
      reducedMotion:
        typeof parsed.reducedMotion === 'boolean' ? parsed.reducedMotion : fallback.reducedMotion,
      quickTempo: typeof parsed.quickTempo === 'boolean' ? parsed.quickTempo : fallback.quickTempo,
    }
  } catch {
    return fallback
  }
}

export const useAppearanceStore = defineStore('appearance', () => {
  ensureSweepCompletionObserver()
  const initial = loadStoredAppearance()

  const theme = ref<ThemeMode>(initial.theme)
  const finish = ref<GlassFinishPreset>(initial.finish)
  const reducedMotion = ref<boolean>(initial.reducedMotion)
  const quickTempo = ref<boolean>(initial.quickTempo)

  const isDark = computed(() => theme.value === 'dark')

  /** 根据材质预设与明暗模式计算卡片的光学色罩与模糊度 */
  const cardTint = computed(() => {
    if (finish.value === 'clear') return isDark.value ? 0.46 : 0.62
    if (finish.value === 'frosted') return isDark.value ? 0.8 : 0.9
    return isDark.value ? 0.66 : 0.8
  })

  const cardBlur = computed(() => {
    if (finish.value === 'clear') return 2
    if (finish.value === 'frosted') return 14
    return 7
  })

  /** 底部导航栏采用固定稳定的高可读度参数 */
  const barTint = computed(() => (isDark.value ? 0.86 : 0.9))
  const barBlur = computed(() => 16)

  function syncDom() {
    if (typeof document === 'undefined') return
    const root = document.documentElement
    root.dataset.theme = theme.value
    root.dataset.finish = finish.value
    root.dataset.reducedMotion = String(reducedMotion.value)
    root.classList.toggle('dark', theme.value === 'dark')
    try {
      setGlassTempo(quickTempo.value ? 'quick' : 'default')
    } catch {
      // jsdom 测试环境下忽略动画引擎降级异常
    }
    refreshAllGlassSurfaces()
  }

  function persist() {
    try {
      const payload: StoredAppearance = {
        theme: theme.value,
        finish: finish.value,
        reducedMotion: reducedMotion.value,
        quickTempo: quickTempo.value,
      }
      localStorage.setItem(STORAGE_KEY, JSON.stringify(payload))
    } catch {
      // 存储受限时忽略
    }
  }

  function setTheme(next: ThemeMode) {
    theme.value = next
  }

  function toggleTheme() {
    theme.value = theme.value === 'dark' ? 'light' : 'dark'
  }

  function setFinish(next: GlassFinishPreset) {
    finish.value = next
  }

  function setReducedMotion(next: boolean) {
    reducedMotion.value = next
  }

  function setQuickTempo(next: boolean) {
    quickTempo.value = next
  }

  watch(
    [theme, finish, reducedMotion, quickTempo],
    () => {
      syncDom()
      persist()
    },
    { immediate: true, flush: 'sync' },
  )

  return {
    theme,
    finish,
    reducedMotion,
    quickTempo,
    isDark,
    cardTint,
    cardBlur,
    barTint,
    barBlur,
    setTheme,
    toggleTheme,
    setFinish,
    setReducedMotion,
    setQuickTempo,
    syncDom,
  }
})
