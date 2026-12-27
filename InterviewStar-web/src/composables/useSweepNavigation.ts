import { nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { sweepFrom, sweepPage, type SweepFrom } from '@thegw/liquidglass-vue'
import {
  dispatchGlassRefreshNow,
  useAppearanceStore,
  type ThemeMode,
} from '@/stores/appearance'

export const LOGIN_SWEEP_COLORS = ['#153e84', '#0d72d7', '#43b6ff', '#ddf3ff'] as const
export const DARK_THEME_SWEEP_COLORS = ['#0a1933', '#153e84', '#1d5bbf', '#78c5ff'] as const
export const LIGHT_THEME_SWEEP_COLORS = ['#153e84', '#0d72d7', '#43b6ff', '#ddf3ff'] as const

/**
 * 等待 LiquidGlass WebGL 引擎在下一帧完成所有玻璃宿主的新主题重绘（约 32ms，远小于 sweepPage 200ms 超时），
 * 确保 sweepPage 采集 revealed 快照时背景与全部玻璃组件已经 100% 同步到新主题，避免组件慢一拍切换。
 */
async function waitGlassRepaintFrames(frames = 2): Promise<void> {
  if (
    typeof window === 'undefined' ||
    typeof requestAnimationFrame !== 'function' ||
    (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent))
  ) {
    return
  }
  for (let i = 0; i < frames; i++) {
    await new Promise<void>((resolve) => {
      requestAnimationFrame(() => resolve())
    })
  }
}

export const sweepAdapter = {
  run: (options: Parameters<typeof sweepPage>[0]) => sweepPage(options),
}

export function useSweepNavigation() {
  const router = useRouter()
  const appearance = useAppearanceStore()

  async function navigateWithSweep(
    targetPath: string,
    options?: {
      trigger?: Element | EventTarget | null
      from?: SweepFrom
      colors?: readonly string[] | null
      work?: Promise<unknown>
    },
  ) {
    // 先完成登录等异步请求，再按组件库官方默认参数触发 sweepPage（不覆写 tune，使用默认 wave 光学扫幕）
    if (options?.work) {
      await options.work
    }

    const change = async () => {
      await router.push(targetPath)
      await nextTick()
      // 路由切换新挂载的 GlassCard 需先等 1 帧让 IntersectionObserver 置为 visible，
      // 再派发 glass-refresh 并等 2 帧完成 WebGL 首帧绘制（总计约 48ms，远低于 sweepPage 200ms 超时），
      // 确保 sweepPage 拍 revealed 快照时目标页玻璃组件已完全就绪，不再慢一帧。
      await waitGlassRepaintFrames(1)
      dispatchGlassRefreshNow()
      await waitGlassRepaintFrames(2)
    }

    const triggerEl = options?.trigger instanceof Element ? options.trigger : null

    if (appearance.reducedMotion || !triggerEl) {
      await change()
      return
    }

    const started = sweepAdapter.run({
      ...sweepFrom(triggerEl, options?.from ?? 'center'),
      colors: options?.colors ?? LOGIN_SWEEP_COLORS,
      work: Promise.resolve(),
      change,
    })

    if (!started) {
      await change()
    }
  }

  function switchThemeWithSweep(
    nextTheme: ThemeMode,
    trigger?: Element | EventTarget | null,
    from: SweepFrom = 'top',
  ) {
    if (appearance.theme === nextTheme) return

    const change = async () => {
      appearance.setTheme(nextTheme)
      await nextTick()
      dispatchGlassRefreshNow()
      await waitGlassRepaintFrames(2)
    }

    if (appearance.reducedMotion) {
      void change()
      return
    }

    const colors = nextTheme === 'dark' ? DARK_THEME_SWEEP_COLORS : LIGHT_THEME_SWEEP_COLORS
    const origin =
      trigger instanceof Element
        ? sweepFrom(trigger, from)
        : {
            at: {
              x: typeof window !== 'undefined' ? window.innerWidth - 72 : 0,
              y: 36,
            },
            from: 'top' as SweepFrom,
          }

    const started = sweepAdapter.run({
      ...origin,
      colors,
      work: Promise.resolve(),
      change,
    })

    if (!started) {
      void change()
    }
  }

  function toggleThemeWithSweep(trigger?: Element | EventTarget | null) {
    const next: ThemeMode = appearance.isDark ? 'light' : 'dark'
    switchThemeWithSweep(next, trigger, 'top')
  }

  return {
    navigateWithSweep,
    switchThemeWithSweep,
    toggleThemeWithSweep,
  }
}
