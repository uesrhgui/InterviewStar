<script setup lang="ts">
import { computed, ref, watch, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  GlassMenu,
  GlassTabBar,
  toast,
  type GlassMenuEntry,
  type GlassTabBarItem,
} from '@thegw/liquidglass-vue'
import {
  BookOpen,
  CalendarCheck2,
  CheckCircle2,
  Compass,
  Crown,
  FolderClock,
  Mic,
  Search,
  Shield,
  Sparkles,
  UserRound,
} from 'lucide-vue-next'
import AppearancePopover from '@/components/common/AppearancePopover.vue'
import GlobalSearchSheet from '@/components/common/GlobalSearchSheet.vue'
import { useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'
import { useSignInStore } from '@/stores/signIn'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const appearance = useAppearanceStore()
const signIn = useSignInStore()

const searchOpen = ref(false)

watch(
  () => [auth.token, auth.user?.id] as const,
  ([token]) => {
    if (token) {
      void signIn.ensureYearLoaded().catch(() => {
        // 静默容错，交由后续重试
      })
    }
  },
  { immediate: true },
)

const tabItems: readonly GlassTabBarItem[] = [
  { value: '/', label: '工作台' },
  { value: '/banks', label: '题库' },
  { value: '/interviews/new', label: 'AI 面试' },
  { value: '/interviews', label: '档案' },
  { value: '/membership', label: '会员' },
]

const tabIcons: Record<string, Component> = {
  '/': Compass,
  '/banks': BookOpen,
  '/interviews/new': Mic,
  '/interviews': FolderClock,
  '/membership': Crown,
}

/** 沉浸任务页隐藏底部 GlassTabBar，把视野留给核心答题/面试区 */
const isImmersiveRoute = computed(() => Boolean(route.meta.immersive))

const activeTabValue = computed<string | null>(() => {
  const path = route.path
  if (path === '/') return '/'
  if (path.startsWith('/banks') || path.startsWith('/my/banks') || path.startsWith('/practice')) {
    return '/banks'
  }
  if (path === '/interviews/new') return '/interviews/new'
  if (path.startsWith('/interviews')) return '/interviews'
  if (path.startsWith('/membership')) return '/membership'
  return null
})

const accountMenuItems = computed<GlassMenuEntry[]>(() => {
  const items: GlassMenuEntry[] = [
    { value: 'profile', label: '个人中心与签到热力图' },
    { value: 'my-banks', label: '我的私人题库' },
    { value: 'membership', label: '会员权益与额度' },
  ]
  if (auth.isAdmin) {
    items.push({ value: 'admin', label: '进入管理员驾驶舱' })
  }
  items.push({ value: 'about-author', label: '关于作者' })
  items.push({ value: 'logout', label: '退出登录', destructive: true })
  return items
})

async function handleTabChange(nextPath: string) {
  if (nextPath && nextPath !== route.path) {
    await router.push(nextPath)
  }
}

async function handleQuickSignIn() {
  if (signIn.signedToday || signIn.signingIn) return
  try {
    const changed = await signIn.signInToday()
    if (changed) {
      toast({
        title: '今日打卡成功',
        description: `${signIn.currentYear} 年累计打卡已同步更新为 ${signIn.currentYearDays.length} 天。`,
        type: 'success',
      })
    }
  } catch {
    toast({
      title: '签到请求失败',
      description: '请稍后重试。',
      type: 'error',
    })
  }
}

async function handleAccountSelect(action: string) {
  if (action === 'profile') {
    await router.push('/profile')
  } else if (action === 'my-banks') {
    await router.push('/my/banks')
  } else if (action === 'membership') {
    await router.push('/membership')
  } else if (action === 'admin') {
    await router.push('/admin/dashboard')
  } else if (action === 'about-author') {
    window.open('http://www.junnote.cn', '_blank', 'noopener,noreferrer')
  } else if (action === 'logout') {
    await auth.logoutSession()
    toast({ title: '已安全退出登录', type: 'default' })
    await router.push('/login')
  }
}
</script>

<template>
  <div
    class="relative flex min-h-screen flex-col"
    :class="{ 'pb-[var(--is-tabbar-safe-space)]': !isImmersiveRoute }"
  >
    <!-- 顶部固定样式毛玻璃条（不对底部滚过内容做 WebGL 边缘折射） -->
    <header class="sticky top-0 z-30 mx-auto w-full max-w-7xl px-3 pt-3 sm:px-6">
      <div class="is-fixed-navbar flex h-15 items-center justify-between gap-3 rounded-2xl px-3.5 sm:px-5">
        <div class="flex min-w-0 items-center gap-2.5">
          <RouterLink
            to="/"
            class="flex items-center gap-2.5 text-inherit no-underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--is-accent-primary)]"
          >
            <span
              class="grid size-9 shrink-0 place-items-center rounded-xl bg-[var(--is-accent-primary)] text-white shadow-sm"
            >
              <Sparkles :size="17" aria-hidden="true" />
            </span>
            <span class="font-display text-base font-bold tracking-tight">InterviewStar</span>
          </RouterLink>

          <span
            v-if="route.meta.title"
            class="hidden truncate border-l border-[var(--is-border-subtle)] pl-3 text-xs font-medium text-[var(--is-text-secondary)] md:inline"
          >
            {{ route.meta.title }}
          </span>
        </div>

        <div class="flex items-center gap-2">
          <button
            type="button"
            class="is-nav-pill"
            aria-label="打开全站搜索"
            @click="searchOpen = true"
          >
            <Search :size="14" aria-hidden="true" />
            <span class="hidden sm:inline">搜索</span>
          </button>

          <button
            type="button"
            class="is-nav-pill"
            data-testid="navbar-signin-btn"
            :disabled="signIn.signedToday || signIn.signingIn || signIn.loadingCurrentYear"
            @click="handleQuickSignIn"
          >
            <CheckCircle2
              v-if="signIn.signedToday"
              :size="14"
              class="text-[var(--is-accent-success)]"
              aria-hidden="true"
            />
            <CalendarCheck2
              v-else
              :size="14"
              class="text-[var(--is-accent-teal)]"
              aria-hidden="true"
            />
            <span>
              {{ signIn.signingIn ? '签到中…' : signIn.signedToday ? '已打卡' : '打卡' }}
            </span>
          </button>

          <button
            v-if="auth.isAdmin"
            type="button"
            class="is-nav-pill is-nav-pill--primary hidden sm:inline-flex"
            data-testid="enter-admin-btn"
            @click="router.push('/admin/dashboard')"
          >
            <Shield :size="14" aria-hidden="true" />
            <span>管理台</span>
          </button>

          <span
            v-if="auth.isVip"
            class="hidden items-center rounded-full bg-amber-500/16 px-2.5 py-1 text-[11px] font-bold tracking-wide text-amber-700 lg:inline-flex dark:bg-amber-400/18 dark:text-amber-300"
          >
            {{ auth.isAdmin ? 'ADMIN' : 'VIP' }}
          </span>

          <AppearancePopover />

          <GlassMenu
            mode="dropdown"
            side="bottom"
            align="end"
            :side-offset="10"
            :label="auth.displayName"
            :items="accountMenuItems"
            @select="handleAccountSelect"
          >
            <template #trigger>
              <span class="inline-flex items-center gap-1.5 text-xs font-semibold">
                <img
                  v-if="auth.user?.userAvatar"
                  :src="auth.user.userAvatar"
                  :alt="auth.displayName"
                  class="size-5 rounded-full object-cover"
                />
                <UserRound v-else :size="15" aria-hidden="true" />
                <span class="max-w-24 truncate">{{ auth.displayName }}</span>
              </span>
            </template>
          </GlassMenu>
        </div>
      </div>
    </header>

    <!-- 页面主工作区 -->
    <main
      id="main-content"
      tabindex="-1"
      class="mx-auto w-full max-w-7xl flex-1 px-3 py-5 sm:px-6 sm:py-7"
    >
      <RouterView />
    </main>

    <!-- 底部固定形态导航栏：关闭随滚动收缩跳变，保持固定图文样式与柔和磨砂衬底 -->
    <GlassTabBar
      v-if="!isImmersiveRoute"
      class="is-fixed-tabbar"
      :model-value="activeTabValue"
      :items="tabItems"
      label="主导航栏"
      mode="both"
      :collapse-on-scroll="false"
      :live="false"
      search-label="全站搜索"
      :search-active="searchOpen"
      :tint="appearance.barTint"
      :blur="appearance.barBlur"
      data-testid="main-tabbar"
      @update:model-value="handleTabChange"
      @search="searchOpen = !searchOpen"
    >
      <template #icon="{ item }">
        <component :is="tabIcons[item.value] ?? Compass" :size="18" aria-hidden="true" />
      </template>
    </GlassTabBar>

    <GlobalSearchSheet v-model="searchOpen" />
  </div>
</template>
