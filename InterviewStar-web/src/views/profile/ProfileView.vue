<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  GlassActionButton,
  GlassBadge,
  GlassButton,
  GlassCard,
  GlassInput,
  GlassRadioGroup,
  GlassSwitch,
  GlassTabs,
  toast,
} from '@thegw/liquidglass-vue'
import {
  AlertTriangle,
  CheckCircle2,
  KeyRound,
  Palette,
  UserRound,
} from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import { ApiError } from '@/api/client'
import { getWeakPoints } from '@/api/reports'
import type { WeakPoint } from '@/api/types'
import SignInHeatmapSvg from '@/components/charts/SignInHeatmapSvg.vue'
import AppDialog from '@/components/common/AppDialog.vue'
import { useSweepNavigation } from '@/composables/useSweepNavigation'
import {
  useAppearanceStore,
  type GlassFinishPreset,
  type ThemeMode,
} from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'
import { useSignInStore } from '@/stores/signIn'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const appearance = useAppearanceStore()
const signIn = useSignInStore()
const { switchThemeWithSweep } = useSweepNavigation()

const validTabs = new Set(['profile', 'signin', 'weakpoints', 'appearance'])
const initialTab =
  typeof route.query.tab === 'string' && validTabs.has(route.query.tab)
    ? route.query.tab
    : 'profile'
const activeTab = ref<string | null>(initialTab)
const tabOptions = [
  { value: 'profile', label: '个人资料与安全' },
  { value: 'signin', label: '年度签到热力图' },
  { value: 'weakpoints', label: '薄弱点档案' },
  { value: 'appearance', label: '光学外观偏好' },
] as const

// 完整个人资料（对齐后端 /user/edit）
const userName = ref('')
const userAvatar = ref('')
const userProfile = ref('')
const phoneNumber = ref('')
const email = ref('')
const grade = ref('')
const workExperience = ref('')
const expertiseDirection = ref('')

// 安全修改密码弹窗（对齐后端 /user/update/password）
const passwordDialogOpen = ref(false)
const oldPassword = ref('')
const newPassword = ref('')
const checkPassword = ref('')
const passwordError = ref('')
const savingPassword = ref(false)

// 签到与薄弱点
const currentYear = new Date().getFullYear()
const selectedYear = ref(currentYear)
const yearChoices = [currentYear, currentYear - 1, currentYear - 2]
const signedDays = computed(() => signIn.daysForYear(selectedYear.value))
const weakPoints = ref<WeakPoint[]>([])
const themeSectionRef = ref<HTMLElement | null>(null)

const themeRadio = computed<string | null>({
  get: () => appearance.theme,
  set: (val) => {
    if (val === 'light' || val === 'dark') {
      switchThemeWithSweep(val as ThemeMode, themeSectionRef.value, 'center')
    }
  },
})

const finishRadio = computed<string | null>({
  get: () => appearance.finish,
  set: (val) => {
    if (val === 'hybrid' || val === 'clear' || val === 'frosted') {
      appearance.setFinish(val as GlassFinishPreset)
    }
  },
})

function syncFormFromUser() {
  const u = auth.user
  if (!u) return
  userName.value = u.userName ?? ''
  userAvatar.value = u.userAvatar ?? ''
  userProfile.value = u.userProfile ?? ''
  phoneNumber.value = u.phoneNumber ?? ''
  email.value = u.email ?? ''
  grade.value = u.grade ?? ''
  workExperience.value = u.workExperience ?? ''
  expertiseDirection.value = u.expertiseDirection ?? ''
}

async function loadSignIn(year: number) {
  try {
    await signIn.ensureYearLoaded(year)
  } catch {
    // 静默容错
  }
}

async function loadProfileData() {
  await auth.hydrateUser(true)
  syncFormFromUser()
  const [, wpRes] = await Promise.allSettled([
    loadSignIn(selectedYear.value),
    getWeakPoints(),
  ])
  if (wpRes.status === 'fulfilled') {
    weakPoints.value = wpRes.value ?? []
  }
}

async function handleSaveProfile() {
  await authApi.editCurrentUser({
    userName: userName.value.trim(),
    userAvatar: userAvatar.value.trim(),
    userProfile: userProfile.value.trim(),
    phoneNumber: phoneNumber.value.trim(),
    email: email.value.trim(),
    grade: grade.value.trim(),
    workExperience: workExperience.value.trim(),
    expertiseDirection: expertiseDirection.value.trim(),
  })
  await auth.hydrateUser(true)
  syncFormFromUser()
  toast({
    title: '个人资料已更新',
    description: '全部求职画像字段已同步保存至 Identity 服务。',
    type: 'success',
  })
}

async function handleUpdatePassword() {
  passwordError.value = ''
  if (!oldPassword.value) {
    passwordError.value = '请输入当前密码'
    return
  }
  if (newPassword.value.length < 8) {
    passwordError.value = '新密码长度不能少于 8 位'
    return
  }
  if (newPassword.value !== checkPassword.value) {
    passwordError.value = '两次输入的新密码不一致'
    return
  }

  savingPassword.value = true
  try {
    await authApi.updateMyPassword({
      oldPassword: oldPassword.value,
      newPassword: newPassword.value,
      checkPassword: checkPassword.value,
    })
    passwordDialogOpen.value = false
    oldPassword.value = ''
    newPassword.value = ''
    checkPassword.value = ''
    toast({
      title: '密码修改成功',
      description: '下次登录请使用新密码。',
      type: 'success',
    })
  } catch (error) {
    passwordError.value = error instanceof ApiError ? error.message : '修改密码失败'
  } finally {
    savingPassword.value = false
  }
}

watch(
  () => route.query.tab,
  (tab) => {
    if (typeof tab === 'string' && validTabs.has(tab)) {
      activeTab.value = tab
    }
  },
)

watch(selectedYear, (year) => {
  void loadSignIn(year)
})

onMounted(() => {
  syncFormFromUser()
  void loadProfileData()
})
</script>

<template>
  <div class="mx-auto max-w-5xl space-y-6">
    <!-- 顶部个人信息英雄玻璃卡 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="flex flex-col justify-between gap-5 rounded-3xl p-6 sm:flex-row sm:items-center"
    >
      <div class="flex items-center gap-4">
        <div
          class="grid size-16 shrink-0 place-items-center overflow-hidden rounded-2xl border border-[var(--is-border-highlight)] bg-[var(--is-bg-elevated)]"
        >
          <img
            v-if="userAvatar"
            :src="userAvatar"
            :alt="auth.displayName"
            class="size-full object-cover"
          />
          <UserRound v-else :size="28" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
        </div>
        <div class="space-y-1">
          <div class="flex flex-wrap items-center gap-2">
            <h1 class="m-0 font-display text-2xl font-extrabold">{{ auth.displayName }}</h1>
            <GlassBadge
              :text="auth.isAdmin ? 'ADMIN' : auth.isVip ? 'VIP 会员' : '标准用户'"
              :speed="0.25"
              :class="auth.isAdmin ? 'bg-sky-700 text-white' : auth.isVip ? 'bg-amber-600 text-white' : 'bg-slate-600 text-white'"
            />
          </div>
          <p class="m-0 text-xs text-[var(--is-text-secondary)]">
            {{ userProfile || '完善你的目标岗位、擅长方向与求职简介，让模拟面试更贴合你的真实背景。' }}
          </p>
        </div>
      </div>

      <div class="flex flex-wrap items-center gap-2">
        <span
          v-if="signIn.signedToday"
          class="inline-flex h-8 items-center gap-1.5 rounded-full border border-emerald-500/25 bg-emerald-500/12 px-3 text-xs font-semibold text-emerald-700 dark:text-emerald-300"
          data-testid="profile-signin-status"
        >
          <CheckCircle2 :size="13" aria-hidden="true" />
          今日已打卡
        </span>
        <GlassButton size="sm" icon-position="start" data-testid="open-password-dialog" @click="passwordDialogOpen = true">
          <template #icon><KeyRound :size="14" aria-hidden="true" /></template>
          修改密码
        </GlassButton>
      </div>
    </GlassCard>

    <GlassTabs
      v-model="activeTab"
      :options="tabOptions"
      label="个人中心分类"
      size="md"
    />

    <!-- 1. 个人资料表单 -->
    <GlassCard
      v-if="activeTab === 'profile'"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      class="space-y-5 rounded-3xl p-6"
    >
      <div class="space-y-1">
        <h2 class="m-0 text-lg font-bold">求职资料与联系方式</h2>
        <p class="m-0 text-xs text-[var(--is-text-muted)]">
          完整对接 Identity 服务 `/api/v1/user/edit`，支持头像链接、年级、工作经验与擅长方向。
        </p>
      </div>

      <div class="grid gap-4 sm:grid-cols-2">
        <GlassInput v-model="userName" label="昵称" placeholder="你的显示名称" clearable data-testid="profile-username-input" />
        <GlassInput v-model="userAvatar" label="头像 URL" placeholder="https://example.com/avatar.png" clearable />
        <GlassInput v-model="email" type="email" label="邮箱" placeholder="name@example.com" clearable />
        <GlassInput v-model="phoneNumber" label="手机号" placeholder="选填" clearable />
        <GlassInput v-model="grade" label="年级 / 届别" placeholder="例如：2026 届本科 / 研二" clearable />
        <GlassInput v-model="workExperience" label="工作或实习经历" placeholder="例如：1 段中厂 Java 后端实习" clearable />
        <GlassInput v-model="expertiseDirection" label="擅长技术方向" placeholder="例如：分布式微服务、Redis、JVM" clearable class="sm:col-span-2" />
        <GlassInput v-model="userProfile" label="个人简介" placeholder="一句话介绍你的技术特长与求职目标" clearable class="sm:col-span-2" />
      </div>

      <div class="flex justify-end pt-2">
        <GlassActionButton
          size="md"
          material="tinted"
          label="保存全部资料"
          pending-label="正在保存…"
          success-label="保存成功"
          retry-label="保存失败，重试"
          :action="handleSaveProfile"
          class="bg-[var(--is-accent-primary)] text-white"
          data-testid="save-profile-btn"
        />
      </div>
    </GlassCard>

    <!-- 2. 年度签到热力图 -->
    <GlassCard
      v-else-if="activeTab === 'signin'"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      class="space-y-5 rounded-3xl p-6"
    >
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 class="m-0 text-lg font-bold">年度签到热力图</h2>
          <p class="m-0 text-xs text-[var(--is-text-muted)]">
            数据实时来自 Redis Bitmap（`/api/v1/user/get/sign_in`），悬停方格可查看具体日期。
          </p>
        </div>

        <div class="flex items-center gap-1.5">
          <GlassButton
            v-for="yr in yearChoices"
            :key="yr"
            size="sm"
            :material="selectedYear === yr ? 'tinted' : 'clear'"
            :class="selectedYear === yr ? 'bg-[var(--is-accent-primary)] text-white' : ''"
            @click="selectedYear = yr"
          >
            {{ yr }} 年
          </GlassButton>
        </div>
      </div>

      <SignInHeatmapSvg :year="selectedYear" :signed-days="signedDays" />
    </GlassCard>

    <!-- 3. 薄弱点成长档案 -->
    <GlassCard
      v-else-if="activeTab === 'weakpoints'"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      class="space-y-4 rounded-3xl p-6"
    >
      <div class="flex items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <AlertTriangle :size="18" class="text-[var(--is-accent-coral)]" aria-hidden="true" />
          <h2 class="m-0 text-lg font-bold">最近 30 天薄弱点档案</h2>
        </div>
        <span class="text-xs text-[var(--is-text-muted)]">按最新得分从低到高排序</span>
      </div>

      <div v-if="weakPoints.length" class="grid gap-3 sm:grid-cols-2">
        <div
          v-for="wp in [...weakPoints].sort((a, b) => a.latestScore - b.latestScore)"
          :key="wp.id"
          class="space-y-2.5 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4"
        >
          <div class="flex items-center justify-between gap-2">
            <strong class="text-sm">{{ wp.topic }}</strong>
            <span class="font-display text-base font-extrabold text-[var(--is-accent-coral)] tabular-nums">
              {{ Math.round(wp.latestScore) }} 分
            </span>
          </div>
          <div class="h-2 overflow-hidden rounded-full bg-[var(--is-border-subtle)]">
            <div
              class="h-full rounded-full bg-[var(--is-accent-coral)]"
              :style="{ width: `${Math.max(6, Math.min(100, wp.latestScore))}%` }"
            />
          </div>
          <div class="flex items-center justify-between text-xs text-[var(--is-text-muted)]">
            <span>命中 {{ wp.hitCount }} 次 · 失分 {{ wp.wrongCount }} 次</span>
            <button
              type="button"
              class="cursor-pointer border-0 bg-transparent p-0 text-xs font-semibold text-[var(--is-accent-primary)] hover:underline"
              @click="router.push({ path: '/banks', query: { keyword: wp.topic } })"
            >
              定向刷题 →
            </button>
          </div>
        </div>
      </div>
      <p v-else class="m-0 py-8 text-center text-xs text-[var(--is-text-muted)]">
        当前没有薄弱点记录，完成 AI 模拟面试后这里会自动汇总待攻克的知识点。
      </p>
    </GlassCard>

    <!-- 4. 光学外观偏好 -->
    <GlassCard
      v-else
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      class="space-y-5 rounded-3xl p-6"
    >
      <div class="flex items-center gap-2">
        <Palette :size="18" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
        <h2 class="m-0 text-lg font-bold">光学舞台与扫幕偏好</h2>
      </div>

      <div ref="themeSectionRef" class="grid gap-6 md:grid-cols-2">
        <GlassRadioGroup
          v-model="themeRadio"
          name="profile-theme"
          label="黑夜 / 白天模式（触发扫幕过渡）"
          :theme="appearance.theme"
          :options="[
            { value: 'light', label: '日光晨雾（白天）', description: '明亮通透的冷天蓝渐变舞台' },
            { value: 'dark', label: '星夜极光（黑夜）', description: '深邃午夜星云与高对比折射光边' },
          ]"
        />

        <GlassRadioGroup
          v-model="finishRadio"
          name="profile-finish"
          label="玻璃折射质感"
          :theme="appearance.theme"
          :options="[
            { value: 'hybrid', label: '智能混合（推荐）', description: '均衡光学折射与正文可读性' },
            { value: 'clear', label: '清透液态', description: '低色罩、强折射的通透玻璃表现' },
            { value: 'frosted', label: '柔雾磨砂', description: '更高色罩与柔和模糊，适合长时刷题' },
          ]"
        />
      </div>

      <div class="grid gap-4 border-t border-[var(--is-border-subtle)] pt-4 sm:grid-cols-2">
        <GlassSwitch
          :model-value="appearance.reducedMotion"
          label="减弱动态光效"
          description="关闭舞台光带飘动与扫幕波浪动画"
          :theme="appearance.theme"
          @update:model-value="appearance.setReducedMotion"
        />
        <GlassSwitch
          :model-value="appearance.quickTempo"
          label="两倍速弹性反馈"
          description="全局调用 setGlassTempo('quick')"
          :theme="appearance.theme"
          @update:model-value="appearance.setQuickTempo"
        />
      </div>
    </GlassCard>

    <!-- 修改密码弹窗 -->
    <AppDialog
      v-model="passwordDialogOpen"
      title="修改登录密码"
      description="新密码长度需不少于 8 位，修改成功后下次登录立即生效。"
      confirm-label="关闭"
    >
      <div class="space-y-3.5 py-2">
        <GlassInput
          v-model="oldPassword"
          type="password"
          label="当前密码"
          placeholder="请输入原密码"
          clearable
          data-testid="old-password-input"
        />
        <GlassInput
          v-model="newPassword"
          type="password"
          label="新密码"
          placeholder="至少 8 位字符"
          clearable
          data-testid="new-password-input"
        />
        <GlassInput
          v-model="checkPassword"
          type="password"
          label="确认新密码"
          placeholder="请再次输入新密码"
          clearable
          data-testid="confirm-new-password-input"
        />
        <p
          v-if="passwordError"
          role="alert"
          class="m-0 rounded-xl bg-rose-500/10 px-3 py-2 text-xs text-rose-600 dark:text-rose-300"
        >
          {{ passwordError }}
        </p>
      </div>
      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" @click="passwordDialogOpen = false">取消</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="savingPassword"
            class="bg-[var(--is-accent-primary)] text-white"
            data-testid="confirm-password-btn"
            @click="handleUpdatePassword"
          >
            {{ savingPassword ? '提交中…' : '确认修改密码' }}
          </GlassButton>
        </div>
      </template>
    </AppDialog>
  </div>
</template>
