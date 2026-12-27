<script setup lang="ts">
import { computed, ref } from 'vue'
import { GlassDialog, GlassRadioGroup, GlassSwitch } from '@thegw/liquidglass-vue'
import { Moon, SlidersHorizontal, Sparkles, Sun } from 'lucide-vue-next'
import { useSweepNavigation } from '@/composables/useSweepNavigation'
import {
  useAppearanceStore,
  type GlassFinishPreset,
  type ThemeMode,
} from '@/stores/appearance'

const appearance = useAppearanceStore()
const { switchThemeWithSweep, toggleThemeWithSweep } = useSweepNavigation()
const open = ref(false)
const themeBtnRef = ref<HTMLButtonElement | null>(null)

const themeOptions = [
  { value: 'light', label: '日光晨雾', description: '明亮冷白光学舞台' },
  { value: 'dark', label: '星夜极光', description: '深邃夜色液态高光' },
] as const

const finishOptions = [
  { value: 'hybrid', label: '智能混合', description: '平衡折射与文字对比度' },
  { value: 'clear', label: '清透液态', description: '更强边缘折射与通透感' },
  { value: 'frosted', label: '柔雾磨砂', description: '长文刷题高对比低干扰' },
] as const

const themeValue = computed<string | null>({
  get: () => appearance.theme,
  set: (val) => {
    if (val === 'light' || val === 'dark') {
      switchThemeWithSweep(val as ThemeMode, themeBtnRef.value, 'top')
    }
  },
})

const finishValue = computed<string | null>({
  get: () => appearance.finish,
  set: (val) => {
    if (val === 'hybrid' || val === 'clear' || val === 'frosted') {
      appearance.setFinish(val as GlassFinishPreset)
    }
  },
})

function handleQuickToggleTheme(event: MouseEvent) {
  const target = event.currentTarget instanceof Element ? event.currentTarget : themeBtnRef.value
  toggleThemeWithSweep(target)
}
</script>

<template>
  <div class="inline-flex items-center gap-2">
    <button
      ref="themeBtnRef"
      type="button"
      class="is-nav-pill"
      :aria-label="appearance.isDark ? '切换到日光白天模式' : '切换到星夜黑夜模式'"
      :aria-pressed="appearance.isDark"
      data-testid="theme-sweep-toggle"
      @click="handleQuickToggleTheme"
    >
      <Sun v-if="appearance.isDark" :size="14" class="text-amber-400" aria-hidden="true" />
      <Moon v-else :size="14" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
      <span class="hidden sm:inline">{{ appearance.isDark ? '星夜' : '日光' }}</span>
    </button>

    <button
      type="button"
      class="is-nav-pill"
      aria-label="打开外观与玻璃材质设置"
      @click="open = true"
    >
      <SlidersHorizontal :size="14" aria-hidden="true" />
      <span class="hidden xl:inline">材质</span>
    </button>

    <GlassDialog
      v-model="open"
      title="光学舞台与玻璃材质"
      description="实时调节全站卡片的折射质感、明暗扫幕模式与动效节奏。"
      confirm-label="完成"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
    >
      <div class="space-y-4 py-2 text-sm">
        <div class="flex items-center gap-2 text-xs font-medium text-[var(--is-text-secondary)]">
          <Sparkles :size="14" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <span>切换舞台明暗时自动触发光波扫幕过渡</span>
        </div>

        <GlassRadioGroup
          v-model="themeValue"
          name="is-theme-mode"
          label="舞台明暗"
          size="sm"
          :theme="appearance.theme"
          :options="themeOptions"
        />

        <GlassRadioGroup
          v-model="finishValue"
          name="is-glass-finish"
          label="卡片玻璃质感"
          size="sm"
          :theme="appearance.theme"
          :options="finishOptions"
        />

        <div class="space-y-2.5 border-t border-[var(--is-border-subtle)] pt-3">
          <GlassSwitch
            :model-value="appearance.reducedMotion"
            label="减弱动态光效"
            description="停用舞台光带流动与波浪扫幕转场"
            size="sm"
            :theme="appearance.theme"
            @update:model-value="appearance.setReducedMotion"
          />
          <GlassSwitch
            :model-value="appearance.quickTempo"
            label="两倍速交互反馈"
            description="加快抽屉与菜单的弹性开合节奏"
            size="sm"
            :theme="appearance.theme"
            @update:model-value="appearance.setQuickTempo"
          />
        </div>
      </div>
    </GlassDialog>
  </div>
</template>
