<script setup lang="ts">
import { computed, ref, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { GlassCard } from '@thegw/liquidglass-vue'
import {
  ArrowLeft,
  BookOpenCheck,
  FileClock,
  LayoutDashboard,
  Search,
  ShieldCheck,
  Users,
} from 'lucide-vue-next'
import AppearancePopover from '@/components/common/AppearancePopover.vue'
import GlobalSearchSheet from '@/components/common/GlobalSearchSheet.vue'
import { useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'

interface AdminNavItem {
  path: string
  label: string
  subtitle: string
  icon: Component
}

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const appearance = useAppearanceStore()
const searchOpen = ref(false)

const navItems: AdminNavItem[] = [
  {
    path: '/admin/dashboard',
    label: '系统总览',
    subtitle: '六域核心指标与动态',
    icon: LayoutDashboard,
  },
  {
    path: '/admin/banks',
    label: '题库与题目运营',
    subtitle: '官方题库、VIP 标记与导入',
    icon: BookOpenCheck,
  },
  {
    path: '/admin/users',
    label: '用户管理',
    subtitle: '角色权限、状态与账号维护',
    icon: Users,
  },
  {
    path: '/admin/audit-logs',
    label: '操作审计日志',
    subtitle: '写操作追踪与 TraceId 排查',
    icon: FileClock,
  },
]

const currentNav = computed(
  () => navItems.find((item) => route.path.startsWith(item.path)) ?? navItems[0]!,
)
</script>

<template>
  <div class="mx-auto flex min-h-screen w-full max-w-[1440px] flex-col gap-5 p-3 sm:p-5 lg:flex-row">
    <!-- 左侧悬浮玻璃导航轨 -->
    <aside class="w-full shrink-0 lg:w-68" aria-label="管理员导航">
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="sticky top-5 flex flex-col gap-4 rounded-3xl p-4"
      >
        <div class="flex items-center justify-between gap-2 border-b border-[var(--is-border-subtle)] pb-3.5">
          <div class="flex items-center gap-2.5">
            <span
              class="grid size-9 place-items-center rounded-xl bg-slate-900 text-white dark:bg-sky-500"
            >
              <ShieldCheck :size="18" aria-hidden="true" />
            </span>
            <div>
              <div class="font-display text-sm font-bold">管理员驾驶舱</div>
              <div class="text-xs text-[var(--is-text-muted)]">{{ auth.displayName }}</div>
            </div>
          </div>
          <span
            class="rounded-full bg-sky-500/15 px-2.5 py-0.5 text-[11px] font-bold text-sky-700 dark:text-sky-300"
          >
            ADMIN
          </span>
        </div>

        <nav class="grid grid-cols-2 gap-2 lg:grid-cols-1">
          <button
            v-for="item in navItems"
            :key="item.path"
            type="button"
            class="flex cursor-pointer items-center gap-3 rounded-2xl border px-3.5 py-2.5 text-left transition-colors"
            :class="
              route.path.startsWith(item.path)
                ? 'border-[var(--is-accent-primary)] bg-[color-mix(in_srgb,var(--is-accent-primary)_14%,transparent)] text-[var(--is-text-primary)]'
                : 'border-transparent bg-transparent text-[var(--is-text-secondary)] hover:bg-[color-mix(in_srgb,var(--is-text-primary)_6%,transparent)]'
            "
            :aria-current="route.path.startsWith(item.path) ? 'page' : undefined"
            @click="router.push(item.path)"
          >
            <component
              :is="item.icon"
              :size="18"
              class="shrink-0 text-[var(--is-accent-primary)]"
              aria-hidden="true"
            />
            <span class="min-w-0">
              <span class="block truncate text-sm font-semibold">{{ item.label }}</span>
              <span class="hidden truncate text-xs text-[var(--is-text-muted)] lg:block">
                {{ item.subtitle }}
              </span>
            </span>
          </button>
        </nav>

        <div class="border-t border-[var(--is-border-subtle)] pt-3">
          <button
            type="button"
            class="is-nav-pill w-full justify-center"
            data-testid="back-to-workspace-btn"
            @click="router.push('/')"
          >
            <ArrowLeft :size="14" aria-hidden="true" />
            <span>返回求职工作台</span>
          </button>
        </div>
      </GlassCard>
    </aside>

    <!-- 右侧管理工作区 -->
    <div class="flex min-w-0 flex-1 flex-col gap-5">
      <header class="is-fixed-navbar sticky top-3 z-30 flex h-15 items-center justify-between gap-3 rounded-2xl px-4 sm:px-6">
        <div>
          <h1 class="m-0 text-base font-bold sm:text-lg">{{ currentNav.label }}</h1>
          <p class="m-0 hidden text-xs text-[var(--is-text-muted)] sm:block">
            {{ currentNav.subtitle }}
          </p>
        </div>

        <div class="flex items-center gap-2">
          <button type="button" class="is-nav-pill" @click="searchOpen = true">
            <Search :size="14" aria-hidden="true" />
            <span>检索</span>
          </button>
          <AppearancePopover />
        </div>
      </header>

      <main id="main-content" tabindex="-1" class="flex-1">
        <RouterView />
      </main>
    </div>

    <GlobalSearchSheet v-model="searchOpen" />
  </div>
</template>
