<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  GlassActionButton,
  GlassBadge,
  GlassButton,
  GlassCard,
  GlassDateReel,
  GlassInput,
  GlassSlider,
  toast,
} from '@thegw/liquidglass-vue'
import {
  AlertTriangle,
  ArrowRight,
  BookOpen,
  CheckCircle2,
  Crown,
  Flame,
  Lock,
  Mic,
  Sparkles,
  Target,
  TrendingUp,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import { getStudyGoal, updateStudyGoal } from '@/api/auth'
import { listInterviewHistory } from '@/api/interviews'
import { getMembershipStatus } from '@/api/membership'
import { listBanks } from '@/api/questions'
import { getWeakPoints } from '@/api/reports'
import type {
  InterviewHistoryItem,
  MembershipStatus,
  QuestionBank,
  UserStudyGoal,
  WeakPoint,
} from '@/api/types'
import QuotaRingSvg from '@/components/charts/QuotaRingSvg.vue'
import ScoreTrendSvg, { type ScorePoint } from '@/components/charts/ScoreTrendSvg.vue'
import AppDialog from '@/components/common/AppDialog.vue'
import { useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'
import { usePracticeStore } from '@/stores/practice'
import { useSignInStore } from '@/stores/signIn'

const router = useRouter()
const auth = useAuthStore()
const appearance = useAppearanceStore()
const practice = usePracticeStore()
const signIn = useSignInStore()

const currentYear = new Date().getFullYear()
const loading = ref(true)
const membership = ref<MembershipStatus | null>(null)
const signInDays = computed(() => signIn.currentYearDays)
const recentInterviews = ref<InterviewHistoryItem[]>([])
const weakPoints = ref<WeakPoint[]>([])
const officialBanks = ref<QuestionBank[]>([])

// B3 求职冲刺目标（云端持久化）
const DEFAULT_STUDY_GOAL: UserStudyGoal = {
  configured: false,
  targetRole: 'Java / AI 后端工程师',
  targetDate: null,
  dailyGoal: 5,
}
const studyGoal = ref<UserStudyGoal>({ ...DEFAULT_STUDY_GOAL })
const targetDialogOpen = ref(false)
const savingTarget = ref(false)
const draftTargetRole = ref('')
const draftTargetDate = ref<string | null>(null)
const draftDailyGoal = ref(5)

const todaySigned = computed(() => signIn.signedToday)

const greetingText = computed(() => {
  const hour = new Date().getHours()
  if (hour < 12) return '早上好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const topWeakPoints = computed(() =>
  [...weakPoints.value].sort((a, b) => a.latestScore - b.latestScore).slice(0, 4),
)

const scorePoints = computed<ScorePoint[]>(() =>
  [...recentInterviews.value]
    .filter((item) => typeof item.overallScore === 'number')
    .slice(0, 6)
    .reverse()
    .map((item) => ({
      id: item.id,
      label: item.createdAt ? item.createdAt.slice(5, 10) : `#${item.id}`,
      score: Number(item.overallScore ?? 0),
    })),
)

const daysUntilTarget = computed(() => {
  const targetStr = studyGoal.value.targetDate
  if (!targetStr) return null
  const diff = Date.parse(targetStr) - Date.now()
  return Math.max(0, Math.ceil(diff / 86_400_000))
})

const masteredCount = computed(() => practice.summary.masteredCount)

const planTasks = computed(() => [
  {
    id: 'signin',
    done: todaySigned.value,
    title: '完成今日求职打卡',
    hint: todaySigned.value
      ? `今日已完成 · 今年累计 ${signInDays.value.length} 天（点击查看热力图）`
      : '点击直接完成今日签到',
    action: () => {
      if (todaySigned.value) {
        void router.push({ path: '/profile', query: { tab: 'signin' } })
      } else {
        void handleSignIn()
      }
    },
  },
  {
    id: 'weak',
    done: topWeakPoints.value.length === 0,
    title: topWeakPoints.value[0]
      ? `强化薄弱知识点：${topWeakPoints.value[0].topic}`
      : '保持题库日常刷题节奏',
    hint: topWeakPoints.value[0]
      ? `最近得分 ${Math.round(topWeakPoints.value[0].latestScore)} 分 · 建议优先复盘`
      : `每日目标 ${studyGoal.value.dailyGoal} 题`,
    action: () => router.push('/banks'),
  },
  {
    id: 'interview',
    done: recentInterviews.value.length > 0,
    title: '完成 1 场全流程 AI 模拟面试',
    hint: membership.value?.unlimited
      ? '管理员不限次数'
      : `本月剩余 ${membership.value?.monthlyInterviewRemaining ?? 0} 次额度`,
    action: () => router.push('/interviews/new'),
  },
])

function formatDateShort(iso?: string): string {
  if (!iso) return '未开通'
  return iso.slice(0, 10)
}

function statusLabel(status: string): string {
  const map: Record<string, string> = {
    COMPLETED: '已完成',
    TERMINATED: '已提前终止',
    INTERRUPTED: '已中断',
    IN_PROGRESS: '进行中',
    CREATED: '待开始',
    FAILED: '异常',
  }
  return map[status] ?? status
}

async function hydrateAndMigrateStudyGoal(remote: UserStudyGoal) {
  if (remote.configured || !auth.user?.id) {
    studyGoal.value = remote
    return
  }
  const legacyKey = `is_practice_local_v1_${auth.user.id}`
  try {
    const raw = localStorage.getItem(legacyKey)
    if (!raw) {
      studyGoal.value = remote
      return
    }
    const parsed = JSON.parse(raw) as {
      target?: { targetRole?: string; targetDate?: string; dailyGoal?: number }
      [key: string]: unknown
    }
    const legacyTarget = parsed?.target
    const hasCustomLegacy =
      legacyTarget &&
      ((legacyTarget.targetRole && legacyTarget.targetRole !== 'Java / AI 后端工程师') ||
        (legacyTarget.targetDate && legacyTarget.targetDate !== '2027-03-15') ||
        (typeof legacyTarget.dailyGoal === 'number' && legacyTarget.dailyGoal !== 5))

    if (!hasCustomLegacy || !legacyTarget) {
      studyGoal.value = remote
      return
    }

    const migrated = await updateStudyGoal({
      targetRole: (legacyTarget.targetRole || DEFAULT_STUDY_GOAL.targetRole).trim(),
      targetDate: legacyTarget.targetDate || null,
      dailyGoal:
        typeof legacyTarget.dailyGoal === 'number'
          ? Math.min(100, Math.max(1, legacyTarget.dailyGoal))
          : DEFAULT_STUDY_GOAL.dailyGoal,
    })
    studyGoal.value = migrated
    delete parsed.target
    if (Object.keys(parsed).length === 0) {
      localStorage.removeItem(legacyKey)
    } else {
      localStorage.setItem(legacyKey, JSON.stringify(parsed))
    }
  } catch {
    studyGoal.value = remote
  }
}

async function loadDashboard() {
  loading.value = true
  const [memRes, , historyRes, weakRes, bankRes, goalRes] = await Promise.allSettled([
    getMembershipStatus(),
    signIn.ensureYearLoaded(currentYear),
    listInterviewHistory({ page: 1, size: 6 }),
    getWeakPoints(),
    listBanks('OFFICIAL', '', 1, 6),
    getStudyGoal(),
    practice.refreshSummary(),
  ])

  if (memRes.status === 'fulfilled') membership.value = memRes.value
  if (historyRes.status === 'fulfilled') recentInterviews.value = historyRes.value.records ?? []
  if (weakRes.status === 'fulfilled') weakPoints.value = weakRes.value ?? []
  if (bankRes.status === 'fulfilled') officialBanks.value = bankRes.value.records ?? []
  if (
    goalRes.status === 'fulfilled' &&
    goalRes.value &&
    typeof goalRes.value === 'object' &&
    typeof goalRes.value.targetRole === 'string'
  ) {
    await hydrateAndMigrateStudyGoal(goalRes.value)
  }
  loading.value = false
}

async function handleSignIn() {
  const changed = await signIn.signInToday()
  if (changed) {
    toast({
      title: '今日打卡成功',
      description: `${currentYear} 年累计打卡已同步更新为 ${signInDays.value.length} 天。`,
      type: 'success',
    })
  }
}

function openTargetEditor() {
  draftTargetRole.value = studyGoal.value.targetRole
  draftTargetDate.value = studyGoal.value.targetDate ?? null
  draftDailyGoal.value = studyGoal.value.dailyGoal
  targetDialogOpen.value = true
}

async function saveTargetPlan() {
  if (savingTarget.value) return
  savingTarget.value = true
  try {
    const saved = await updateStudyGoal({
      targetRole: draftTargetRole.value.trim() || DEFAULT_STUDY_GOAL.targetRole,
      targetDate: draftTargetDate.value || null,
      dailyGoal: draftDailyGoal.value,
    })
    if (saved && typeof saved.targetRole === 'string') {
      studyGoal.value = saved
    }
    targetDialogOpen.value = false
    toast({
      title: '求职冲刺目标已同步保存',
      description: '已保存至个人云端账户，跨设备自动同步每日刷题计划与倒计时。',
      type: 'success',
    })
  } catch (err) {
    toast({
      title: '保存冲刺目标失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    savingTarget.value = false
  }
}

onMounted(() => {
  void loadDashboard()
})
</script>

<template>
  <div class="space-y-6">
    <!-- 顶部 Bento 三联核心卡片（关闭 swell 膨胀，保持清晰间距避免相邻卡片粘连） -->
    <section class="grid gap-6 lg:grid-cols-3">
      <!-- 1. 欢迎与今日打卡 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-4 rounded-3xl p-5 sm:p-6"
      >
        <div class="space-y-2.5">
          <div class="flex items-center justify-between gap-2">
            <span class="inline-flex items-center gap-1.5 text-xs font-semibold text-[var(--is-accent-primary)]">
              <Sparkles :size="14" aria-hidden="true" />
              {{ greetingText }}，求职冲刺中
            </span>
            <GlassBadge
              :text="auth.isAdmin ? 'ADMIN' : membership?.memberActive ? 'VIP 有效' : '免费版'"
              :speed="0.25"
              :class="
                auth.isAdmin
                  ? 'bg-sky-700 text-white'
                  : membership?.memberActive
                    ? 'bg-amber-600 text-white'
                    : 'bg-slate-600 text-white'
              "
            />
          </div>

          <h1 class="m-0 font-display text-2xl font-extrabold tracking-tight" data-testid="dashboard-greeting">
            {{ auth.displayName }}
          </h1>

          <p class="m-0 text-xs leading-relaxed text-[var(--is-text-secondary)]">
            {{ currentYear }} 年累计打卡
            <strong class="font-display text-sm text-[var(--is-accent-primary)] tabular-nums">
              {{ signInDays.length }}
            </strong>
            天 · 已标记掌握
            <strong class="font-display text-sm text-[var(--is-accent-teal)] tabular-nums" data-testid="dashboard-mastered-count">
              {{ masteredCount }}
            </strong>
            题
          </p>
        </div>

        <div class="flex flex-wrap items-center gap-3">
          <button
            v-if="todaySigned"
            type="button"
            disabled
            data-testid="dashboard-signin-btn"
            class="inline-flex h-10 cursor-not-allowed items-center gap-1.5 rounded-full border border-emerald-500/25 bg-emerald-500/12 px-4 text-xs font-semibold text-emerald-700 dark:text-emerald-300"
          >
            <CheckCircle2 :size="15" aria-hidden="true" />
            <span>今日已完成打卡</span>
          </button>
          <GlassActionButton
            v-else
            size="md"
            label="立即每日打卡"
            pending-label="记录打卡中…"
            success-label="打卡成功"
            retry-label="重试打卡"
            :disabled="signIn.signingIn || signIn.loadingCurrentYear"
            :action="handleSignIn"
            data-testid="dashboard-signin-btn"
          />

          <GlassButton size="md" @click="router.push({ path: '/profile', query: { tab: 'signin' } })">
            热力图
          </GlassButton>
        </div>
      </GlassCard>

      <!-- 2. 本月 AI 面试额度环形卡 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex items-center justify-between gap-4 rounded-3xl p-5 sm:p-6"
      >
        <div class="space-y-2.5">
          <div class="flex items-center gap-1.5 text-xs font-semibold text-[var(--is-accent-cyan)]">
            <Mic :size="14" aria-hidden="true" />
            <span>本月 AI 面试额度</span>
          </div>

          <div class="space-y-1">
            <p class="m-0 text-sm font-bold" data-testid="dashboard-quota-summary">
              <template v-if="membership?.unlimited">管理员尊享不限次</template>
              <template v-else-if="membership">
                已用 {{ membership.monthlyInterviewUsed }} / {{ membership.monthlyInterviewLimit }} 次
              </template>
              <template v-else>{{ loading ? '同步额度中…' : '暂未获取额度' }}</template>
            </p>
            <p class="m-0 text-xs text-[var(--is-text-muted)]">
              会员到期：{{ formatDateShort(membership?.memberExpireAt) }}
            </p>
          </div>

          <div class="flex flex-wrap gap-2 pt-1">
            <GlassButton
              size="sm"
              material="tinted"
              class="bg-[var(--is-accent-primary)] text-white"
              @click="router.push('/interviews/new')"
            >
              开启 AI 面试
              <template #icon><ArrowRight :size="14" aria-hidden="true" /></template>
            </GlassButton>
            <GlassButton
              v-if="membership && !membership.unlimited && membership.monthlyInterviewRemaining <= 0"
              size="sm"
              icon-position="start"
              @click="router.push('/membership')"
            >
              <template #icon><Crown :size="14" aria-hidden="true" /></template>
              升级会员
            </GlassButton>
          </div>
        </div>

        <QuotaRingSvg
          :used="membership?.monthlyInterviewUsed ?? 0"
          :limit="membership?.monthlyInterviewLimit ?? 1"
          :unlimited="membership?.unlimited ?? false"
        />
      </GlassCard>

      <!-- 3. 近 30 天薄弱点预警卡 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-3.5 rounded-3xl p-5 sm:p-6"
      >
        <div class="flex items-center justify-between gap-2">
          <span class="inline-flex items-center gap-1.5 text-xs font-semibold text-[var(--is-accent-coral)]">
            <AlertTriangle :size="14" aria-hidden="true" />
            近 30 天高频薄弱点
          </span>
          <span class="text-xs text-[var(--is-text-muted)] tabular-nums">
            共 {{ weakPoints.length }} 项
          </span>
        </div>

        <div v-if="topWeakPoints.length" class="space-y-2">
          <button
            v-for="wp in topWeakPoints"
            :key="wp.id"
            type="button"
            class="flex w-full items-center justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-3 py-2 text-left transition-colors hover:border-[var(--is-accent-primary)]"
            @click="router.push({ path: '/banks', query: { keyword: wp.topic } })"
          >
            <span class="truncate text-xs font-semibold">{{ wp.topic }}</span>
            <span class="ml-2 shrink-0 text-xs font-bold text-[var(--is-accent-coral)] tabular-nums">
              {{ Math.round(wp.latestScore) }} 分
            </span>
          </button>
        </div>
        <p v-else class="m-0 py-3 text-xs text-[var(--is-text-muted)]">
          暂无薄弱点记录。完成一场模拟面试后，系统会自动汇总待强化的核心考点。
        </p>

        <GlassButton size="sm" @click="router.push('/profile')">
          查看完整薄弱点档案
          <template #icon><ArrowRight :size="14" aria-hidden="true" /></template>
        </GlassButton>
      </GlassCard>
    </section>

    <!-- 中行：左面试得分趋势与记录 + 右求职冲刺计划（E2 前端扩展） -->
    <section class="grid gap-6 lg:grid-cols-[1.28fr_0.72fr]">
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-5 rounded-3xl p-5 sm:p-6"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <TrendingUp :size="18" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
            <h2 class="m-0 text-base font-bold">近期模拟面试趋势</h2>
          </div>
          <GlassButton size="sm" @click="router.push('/interviews')">
            全部面试档案
            <template #icon><ArrowRight :size="14" aria-hidden="true" /></template>
          </GlassButton>
        </div>

        <ScoreTrendSvg :points="scorePoints" />

        <div v-if="recentInterviews.length" class="grid gap-2.5 sm:grid-cols-2">
          <button
            v-for="item in recentInterviews.slice(0, 4)"
            :key="item.id"
            type="button"
            class="flex items-center justify-between gap-3 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] p-3.5 text-left transition-colors hover:border-[var(--is-accent-primary)]"
            @click="
              router.push(
                item.status === 'COMPLETED' || item.status === 'TERMINATED'
                  ? `/interviews/${item.id}/report`
                  : `/interviews/${item.id}`,
              )
            "
          >
            <div class="min-w-0">
              <div class="truncate text-sm font-semibold">
                {{ item.position || `模拟面试 #${item.id}` }}
              </div>
              <div class="mt-0.5 text-xs text-[var(--is-text-muted)]">
                {{ statusLabel(item.status) }} · {{ item.createdAt?.slice(0, 10) }}
              </div>
            </div>
            <div class="shrink-0 text-right">
              <strong class="font-display text-lg font-extrabold text-[var(--is-accent-primary)] tabular-nums">
                {{ typeof item.overallScore === 'number' ? Math.round(item.overallScore) : '—' }}
              </strong>
              <span class="block text-[11px] text-[var(--is-text-muted)]">
                {{ item.overallLevel || '待出分' }}
              </span>
            </div>
          </button>
        </div>
      </GlassCard>

      <!-- 求职冲刺看板（云端同步） -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-4 rounded-3xl p-5 sm:p-6"
      >
        <div class="space-y-4">
          <div class="flex items-center justify-between gap-2">
            <div class="flex items-center gap-2">
              <Target :size="18" class="text-[var(--is-accent-teal)]" aria-hidden="true" />
              <h2 class="m-0 text-base font-bold">求职冲刺计划</h2>
            </div>
            <span
              class="inline-flex items-center rounded-full bg-teal-500/14 px-2.5 py-0.5 text-[11px] font-semibold text-teal-700 dark:text-teal-300"
              data-testid="study-target-sync-badge"
            >
              {{ studyGoal.configured ? '云端已同步' : '默认目标' }}
            </span>
          </div>

          <div
            class="flex items-center justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] p-4"
          >
            <div>
              <div class="text-xs text-[var(--is-text-muted)]">目标岗位</div>
              <div class="mt-0.5 text-sm font-bold" data-testid="study-target-role">
                {{ studyGoal.targetRole }}
              </div>
              <div class="mt-1 text-xs text-[var(--is-text-secondary)]">
                每日计划 {{ studyGoal.dailyGoal }} 题 ·
                {{ studyGoal.targetDate ? `目标日期 ${studyGoal.targetDate}` : '未设定冲刺截止日' }}
              </div>
            </div>
            <div class="text-right">
              <strong class="font-display text-2xl font-extrabold text-[var(--is-accent-teal)] tabular-nums">
                {{ daysUntilTarget ?? '—' }}
              </strong>
              <span class="block text-[11px] text-[var(--is-text-muted)]">冲刺倒计时(天)</span>
            </div>
          </div>

          <ul class="m-0 list-none space-y-2 p-0">
            <li v-for="task in planTasks" :key="task.id">
              <button
                type="button"
                class="flex w-full items-center justify-between gap-3 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-3.5 py-2.5 text-left transition-colors hover:border-[var(--is-accent-primary)]"
                @click="task.action()"
              >
                <div class="min-w-0">
                  <div
                    class="truncate text-xs font-semibold"
                    :class="task.done ? 'text-[var(--is-accent-success)]' : ''"
                  >
                    {{ task.done ? '✓ ' : '○ ' }}{{ task.title }}
                  </div>
                  <div class="mt-0.5 truncate text-[11px] text-[var(--is-text-muted)]">
                    {{ task.hint }}
                  </div>
                </div>
                <Flame
                  :size="14"
                  class="shrink-0"
                  :class="task.done ? 'text-[var(--is-accent-success)]' : 'text-[var(--is-text-muted)]'"
                  aria-hidden="true"
                />
              </button>
            </li>
          </ul>
        </div>

        <GlassButton size="sm" data-testid="edit-target-btn" @click="openTargetEditor">
          调整目标岗位与日期
        </GlassButton>
      </GlassCard>
    </section>

    <!-- 底行：官方精选题库速览 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-4 rounded-3xl p-5 sm:p-6"
    >
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <BookOpen :size="18" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <h2 class="m-0 text-base font-bold">官方精选题库速览</h2>
        </div>
        <div class="flex gap-2.5">
          <GlassButton size="sm" @click="router.push('/my/banks')">我的题库</GlassButton>
          <GlassButton size="sm" @click="router.push('/banks')">
            全部题库
            <template #icon><ArrowRight :size="14" aria-hidden="true" /></template>
          </GlassButton>
        </div>
      </div>

      <div v-if="officialBanks.length" class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <button
          v-for="item in officialBanks"
          :key="item.id"
          type="button"
          class="flex min-h-34 cursor-pointer flex-col justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4 text-left text-[var(--is-text-primary)] transition-colors hover:border-[var(--is-accent-primary)]"
          @click="router.push(`/banks/${item.id}`)"
        >
          <div class="flex items-center justify-between gap-2">
            <span class="text-xs font-semibold text-[var(--is-accent-primary)]">官方题库</span>
            <span
              v-if="item.memberOnly"
              class="inline-flex items-center gap-1 rounded-full bg-amber-500/15 px-2 py-0.5 text-[11px] font-semibold text-amber-600 dark:text-amber-300"
            >
              <Lock v-if="item.accessible === false" :size="11" aria-hidden="true" />
              VIP 专享
            </span>
          </div>
          <div class="space-y-1">
            <div class="truncate text-sm font-bold">{{ item.title }}</div>
            <p class="m-0 line-clamp-2 text-xs text-[var(--is-text-secondary)]">
              {{ item.description || '点击进入查看题库详情并开始沉浸刷题。' }}
            </p>
          </div>
        </button>
      </div>
      <p v-else class="m-0 py-6 text-center text-xs text-[var(--is-text-muted)]">
        {{ loading ? '正在加载官方题库…' : '暂无可见官方题库，可在“我的题库”上传个人资料生成专属题库。' }}
      </p>
    </GlassCard>

    <!-- 冲刺目标设置弹窗 -->
    <AppDialog
      v-model="targetDialogOpen"
      title="调整求职冲刺目标"
      description="保存后将实时同步至你的个人账号，用于每日刷题节奏与冲刺倒计时提醒。"
      confirm-label="关闭"
    >
      <div class="space-y-4 py-2">
        <GlassInput
          v-model="draftTargetRole"
          name="targetRole"
          label="目标岗位方向"
          placeholder="例如：Java 高并发后端 / 前端架构实习生"
          clearable
        />
        <div class="space-y-1.5">
          <div class="flex items-center justify-between">
            <span class="block text-xs font-semibold text-[var(--is-text-secondary)]">目标面试日期</span>
            <button
              v-if="draftTargetDate"
              type="button"
              class="cursor-pointer border-0 bg-transparent p-0 text-xs text-[var(--is-text-muted)] hover:underline"
              @click="draftTargetDate = null"
            >
              清空日期
            </button>
          </div>
          <GlassDateReel
            v-model="draftTargetDate"
            label="目标面试日期"
            mode="date"
            :start-year="currentYear"
            :end-year="currentYear + 2"
          />
        </div>
        <GlassSlider
          v-model="draftDailyGoal"
          label="每日刷题目标（道）"
          :min="1"
          :max="30"
          :step="1"
          show-value
          :theme="appearance.theme"
        />
      </div>
      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" :disabled="savingTarget" @click="targetDialogOpen = false">取消</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="savingTarget"
            class="bg-[var(--is-accent-primary)] text-white"
            data-testid="save-target-btn"
            @click="saveTargetPlan"
          >
            {{ savingTarget ? '正在保存…' : '保存目标' }}
          </GlassButton>
        </div>
      </template>
    </AppDialog>
  </div>
</template>
