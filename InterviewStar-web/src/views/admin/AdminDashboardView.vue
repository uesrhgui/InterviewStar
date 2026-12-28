<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { GlassButton, GlassCard, toast } from '@thegw/liquidglass-vue'
import {
  Activity,
  AlertTriangle,
  ArrowRight,
  BookOpenCheck,
  Clock,
  Crown,
  FileClock,
  FileUp,
  Mic,
  RefreshCw,
  Settings2,
  ShieldCheck,
  Users,
} from 'lucide-vue-next'
import { getAdminOverview } from '@/api/admin'
import { ApiError } from '@/api/client'
import type { AdminDashboardOverview } from '@/api/types'
import { useAppearanceStore } from '@/stores/appearance'

const router = useRouter()
const appearance = useAppearanceStore()

const loading = ref(true)
const overview = ref<AdminDashboardOverview | null>(null)

const formattedRevenueTotal = computed(() => {
  const fen = overview.value?.membership?.paidRevenueFen ?? 0
  return (fen / 100).toFixed(2)
})

const formattedRevenueMonth = computed(() => {
  const fen = overview.value?.membership?.paidRevenueThisMonthFen ?? 0
  return (fen / 100).toFixed(2)
})

const formattedConversionRate = computed(() => {
  const raw = overview.value?.membership?.conversionRate ?? 0
  // 后端返回百分比数值（如 25.5 表示 25.5%），保留最多两位小数
  return `${Math.round(Number(raw) * 100) / 100}%`
})

const interviewSegments = computed(() => {
  const iv = overview.value?.interviews
  if (!iv || typeof iv.completed !== 'number') return []
  const sum = Math.max(1, iv.completed + iv.terminated + iv.interrupted + iv.failed + iv.active)
  return [
    { key: 'completed', label: '已完成', count: iv.completed, pct: Math.round((iv.completed / sum) * 100), cls: 'bg-emerald-500' },
    { key: 'active', label: '进行中', count: iv.active, pct: Math.round((iv.active / sum) * 100), cls: 'bg-sky-500' },
    { key: 'terminated', label: '提前终止', count: iv.terminated, pct: Math.round((iv.terminated / sum) * 100), cls: 'bg-amber-500' },
    { key: 'interrupted', label: '超时中断', count: iv.interrupted, pct: Math.round((iv.interrupted / sum) * 100), cls: 'bg-orange-500' },
    { key: 'failed', label: '执行失败', count: iv.failed, pct: Math.round((iv.failed / sum) * 100), cls: 'bg-rose-500' },
  ]
})

function formatDateTime(iso?: string): string {
  if (!iso) return '—'
  const normalized = iso.replace('T', ' ')
  return normalized.length > 19 ? normalized.slice(0, 19) : normalized
}

function actionBadgeClass(action: string): string {
  if (action === 'CREATE') return 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
  if (action === 'DELETE') return 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
  if (action === 'IMPORT') return 'bg-sky-500/15 text-sky-700 dark:text-sky-300'
  return 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
}

async function fetchOverview(isManual = false) {
  loading.value = true
  try {
    overview.value = await getAdminOverview()
    if (isManual) {
      toast({
        title: '系统总览指标已同步',
        description: '注意：后端总览接口启用了 30 秒短时聚合缓存以保护数据库。',
        type: 'default',
      })
    }
  } catch (err) {
    toast({
      title: '加载系统总览失败',
      description: err instanceof ApiError ? err.message : '请确认当前账号具备 ADMIN 权限',
      type: 'error',
    })
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void fetchOverview(false)
})
</script>

<template>
  <section class="space-y-5 pb-8" data-testid="admin-dashboard-view">
    <!-- 顶部状态与刷新控制条 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="flex flex-col justify-between gap-4 rounded-3xl p-5 sm:flex-row sm:items-center sm:px-6"
    >
      <div class="space-y-1">
        <div class="flex flex-wrap items-center gap-2">
          <span class="inline-flex items-center gap-1.5 rounded-full bg-[var(--is-accent-primary)] px-3 py-0.5 text-xs font-bold text-white">
            <Activity :size="13" aria-hidden="true" />
            <span>六域全局运行态势</span>
          </span>
          <span class="inline-flex items-center gap-1 rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-2.5 py-0.5 text-[11px] text-[var(--is-text-muted)]">
            <Clock :size="11" aria-hidden="true" />
            <span>快照时间：{{ formatDateTime(overview?.generatedAt) }}（后端 30s 缓存）</span>
          </span>
        </div>
        <p class="m-0 text-xs text-[var(--is-text-secondary)]">
          实时汇聚身份认证、题库内容、AI 面试、会员计费、文档导入与管理员写操作审计核心指标。
        </p>
      </div>

      <GlassButton
        type="button"
        size="sm"
        :disabled="loading"
        data-testid="refresh-overview-btn"
        @click="fetchOverview(true)"
      >
        {{ loading ? '同步中…' : '刷新数据' }}
        <template #icon>
          <RefreshCw :size="14" :class="{ 'animate-spin': loading }" aria-hidden="true" />
        </template>
      </GlassButton>
    </GlassCard>

    <!-- 六大业务指标域 Bento 矩阵 -->
    <div class="grid gap-5 md:grid-cols-2 xl:grid-cols-3">
      <!-- 1. 用户域 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-4 rounded-3xl p-5"
        data-testid="overview-users-card"
      >
        <div class="flex items-start justify-between">
          <div>
            <span class="text-xs font-semibold text-[var(--is-text-muted)]">用户与身份域</span>
            <div class="mt-1 font-display text-3xl font-extrabold tabular-nums">
              {{ overview?.users?.total ?? 0 }}
            </div>
          </div>
          <span class="grid size-10 place-items-center rounded-2xl bg-sky-500/15 text-sky-600 dark:text-sky-300">
            <Users :size="19" aria-hidden="true" />
          </span>
        </div>

        <div class="grid grid-cols-3 gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3 text-center text-xs">
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">正常启用</div>
            <strong class="font-mono text-sm text-emerald-600 dark:text-emerald-400">{{ overview?.users?.active ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">生效 VIP</div>
            <strong class="font-mono text-sm text-amber-600 dark:text-amber-400">{{ overview?.users?.vip ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">本月新增</div>
            <strong class="font-mono text-sm text-[var(--is-accent-primary)]">+{{ overview?.users?.newThisMonth ?? 0 }}</strong>
          </div>
        </div>

        <div class="flex items-center justify-between text-xs text-[var(--is-text-muted)]">
          <span>管理员 {{ overview?.users?.admins ?? 0 }} · 封禁/停用 {{ (overview?.users?.banned ?? 0) + (overview?.users?.disabled ?? 0) }}</span>
          <button
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 border-0 bg-transparent p-0 font-semibold text-[var(--is-accent-primary)]"
            @click="router.push('/admin/users')"
          >
            <span>管理用户</span>
            <ArrowRight :size="12" aria-hidden="true" />
          </button>
        </div>
      </GlassCard>

      <!-- 2. 题库与内容域 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-4 rounded-3xl p-5"
        data-testid="overview-content-card"
      >
        <div class="flex items-start justify-between">
          <div>
            <span class="text-xs font-semibold text-[var(--is-text-muted)]">题库与题目资产</span>
            <div class="mt-1 font-display text-3xl font-extrabold tabular-nums">
              {{ overview?.content?.totalQuestions ?? 0 }}
              <span class="text-xs font-medium text-[var(--is-text-muted)]">道题目</span>
            </div>
          </div>
          <span class="grid size-10 place-items-center rounded-2xl bg-indigo-500/15 text-indigo-600 dark:text-indigo-300">
            <BookOpenCheck :size="19" aria-hidden="true" />
          </span>
        </div>

        <div class="grid grid-cols-3 gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3 text-center text-xs">
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">官方题库</div>
            <strong class="font-mono text-sm">{{ overview?.content?.officialBanks ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">私人题库</div>
            <strong class="font-mono text-sm">{{ overview?.content?.personalBanks ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">VIP 专享题</div>
            <strong class="font-mono text-sm text-amber-600 dark:text-amber-400">{{ overview?.content?.memberQuestions ?? 0 }}</strong>
          </div>
        </div>

        <div class="flex items-center justify-between text-xs text-[var(--is-text-muted)]">
          <span>官方题 {{ overview?.content?.officialQuestions ?? 0 }} · 本月新题 +{{ overview?.content?.newQuestionsThisMonth ?? 0 }}</span>
          <button
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 border-0 bg-transparent p-0 font-semibold text-[var(--is-accent-primary)]"
            @click="router.push('/admin/banks')"
          >
            <span>运营题库</span>
            <ArrowRight :size="12" aria-hidden="true" />
          </button>
        </div>
      </GlassCard>

      <!-- 3. AI 面试域 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-4 rounded-3xl p-5"
        data-testid="overview-interviews-card"
      >
        <div class="flex items-start justify-between">
          <div>
            <span class="text-xs font-semibold text-[var(--is-text-muted)]">AI 模拟面试运行域</span>
            <div class="mt-1 font-display text-3xl font-extrabold tabular-nums">
              {{ overview?.interviews?.total ?? 0 }}
              <span class="text-xs font-medium text-[var(--is-text-muted)]">场累计</span>
            </div>
          </div>
          <span class="grid size-10 place-items-center rounded-2xl bg-teal-500/15 text-teal-600 dark:text-teal-300">
            <Mic :size="19" aria-hidden="true" />
          </span>
        </div>

        <!-- 状态分布比例条 -->
        <div class="space-y-2">
          <div class="flex h-2.5 w-full overflow-hidden rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_10%,transparent)]">
            <div
              v-for="seg in interviewSegments"
              :key="seg.key"
              :class="seg.cls"
              :style="{ width: `${seg.pct}%` }"
              :title="`${seg.label}: ${seg.count}`"
            />
          </div>
          <div class="flex flex-wrap gap-x-3 gap-y-1 text-[11px] text-[var(--is-text-secondary)]">
            <span v-for="seg in interviewSegments" :key="`lbl-${seg.key}`" class="inline-flex items-center gap-1 tabular-nums">
              <span class="size-1.5 rounded-full" :class="seg.cls" />
              <span>{{ seg.label }} {{ seg.count }}</span>
            </span>
          </div>
        </div>

        <div class="flex items-center justify-between text-xs text-[var(--is-text-muted)]">
          <span>本月 {{ overview?.interviews?.thisMonth ?? 0 }} 场</span>
          <span>沉淀报告 {{ overview?.interviews?.reports ?? 0 }} · 薄弱点 {{ overview?.interviews?.weakPoints ?? 0 }}</span>
        </div>
      </GlassCard>

      <!-- 4. 会员与订单营收域 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-4 rounded-3xl p-5"
        data-testid="overview-membership-card"
      >
        <div class="flex items-start justify-between">
          <div>
            <span class="text-xs font-semibold text-[var(--is-text-muted)]">会员转化与订单营收</span>
            <div class="mt-1 font-display text-3xl font-extrabold text-amber-600 dark:text-amber-400 tabular-nums">
              ¥{{ formattedRevenueTotal }}
            </div>
          </div>
          <span class="grid size-10 place-items-center rounded-2xl bg-amber-500/15 text-amber-600 dark:text-amber-300">
            <Crown :size="19" aria-hidden="true" />
          </span>
        </div>

        <div class="grid grid-cols-3 gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3 text-center text-xs">
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">本月营收</div>
            <strong class="font-mono text-sm">¥{{ formattedRevenueMonth }}</strong>
          </div>
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">已付订单</div>
            <strong class="font-mono text-sm text-emerald-600 dark:text-emerald-400">{{ overview?.membership?.paidOrders ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">VIP 转化率</div>
            <strong class="font-mono text-sm text-[var(--is-accent-primary)]">{{ formattedConversionRate }}</strong>
          </div>
        </div>

        <div class="flex items-center justify-between text-xs text-[var(--is-text-muted)]">
          <span>本月已付 {{ overview?.membership?.paidOrdersThisMonth ?? 0 }} 单</span>
          <span>待支付 {{ overview?.membership?.pendingOrders ?? 0 }} 单</span>
        </div>
      </GlassCard>

      <!-- 5. AI 文档导入任务域 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-4 rounded-3xl p-5"
        data-testid="overview-imports-card"
      >
        <div class="flex items-start justify-between">
          <div>
            <span class="text-xs font-semibold text-[var(--is-text-muted)]">AI 文档解析导入任务</span>
            <div class="mt-1 font-display text-3xl font-extrabold tabular-nums">
              {{ overview?.imports?.total ?? 0 }}
            </div>
          </div>
          <span class="grid size-10 place-items-center rounded-2xl bg-cyan-500/15 text-cyan-600 dark:text-cyan-300">
            <FileUp :size="19" aria-hidden="true" />
          </span>
        </div>

        <div class="grid grid-cols-4 gap-1.5 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3 text-center text-xs">
          <div>
            <div class="text-[10px] text-[var(--is-text-muted)]">处理中</div>
            <strong class="font-mono text-sm text-sky-600 dark:text-sky-400">{{ overview?.imports?.processing ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[10px] text-[var(--is-text-muted)]">成功</div>
            <strong class="font-mono text-sm text-emerald-600 dark:text-emerald-400">{{ overview?.imports?.success ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[10px] text-[var(--is-text-muted)]">部分成功</div>
            <strong class="font-mono text-sm text-amber-600 dark:text-amber-400">{{ overview?.imports?.partialSuccess ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[10px] text-[var(--is-text-muted)]">失败</div>
            <strong class="font-mono text-sm text-rose-600 dark:text-rose-400">{{ overview?.imports?.failed ?? 0 }}</strong>
          </div>
        </div>

        <div class="text-xs text-[var(--is-text-muted)]">
          支持 PDF / DOCX / MD / TXT 结构化拆解并通过 Outbox 同步派生索引。
        </div>
      </GlassCard>

      <!-- 6. 安全操作审计域 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-4 rounded-3xl p-5"
        data-testid="overview-audit-card"
      >
        <div class="flex items-start justify-between">
          <div>
            <span class="text-xs font-semibold text-[var(--is-text-muted)]">不可变操作审计流</span>
            <div class="mt-1 font-display text-3xl font-extrabold tabular-nums">
              {{ overview?.audit?.total ?? 0 }}
            </div>
          </div>
          <span class="grid size-10 place-items-center rounded-2xl bg-slate-500/15 text-slate-700 dark:text-slate-200">
            <ShieldCheck :size="19" aria-hidden="true" />
          </span>
        </div>

        <div class="grid grid-cols-3 gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3 text-center text-xs">
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">今日审计</div>
            <strong class="font-mono text-sm">{{ overview?.audit?.today ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">本月审计</div>
            <strong class="font-mono text-sm">{{ overview?.audit?.thisMonth ?? 0 }}</strong>
          </div>
          <div>
            <div class="text-[11px] text-[var(--is-text-muted)]">今日失败</div>
            <strong
              class="font-mono text-sm"
              :class="(overview?.audit?.failedToday ?? 0) > 0 ? 'text-rose-600 dark:text-rose-400' : 'text-emerald-600 dark:text-emerald-400'"
            >
              {{ overview?.audit?.failedToday ?? 0 }}
            </strong>
          </div>
        </div>

        <div class="flex items-center justify-between text-xs text-[var(--is-text-muted)]">
          <span>独立事务记录管理员写操作</span>
          <button
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 border-0 bg-transparent p-0 font-semibold text-[var(--is-accent-primary)]"
            @click="router.push('/admin/audit-logs')"
          >
            <span>查看审计日志</span>
            <ArrowRight :size="12" aria-hidden="true" />
          </button>
        </div>
      </GlassCard>
    </div>

    <!-- 下半层：平台配置参数快照 + 最近管理员写操作流 -->
    <div class="grid gap-5 lg:grid-cols-[0.82fr_1.18fr]">
      <!-- 平台运行参数 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-4 rounded-3xl p-5 sm:p-6"
        data-testid="overview-platform-config"
      >
        <div class="flex items-center gap-2">
          <Settings2 :size="17" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <h2 class="m-0 font-display text-base font-bold">平台策略与配额快照</h2>
        </div>

        <div class="space-y-2.5 text-xs">
          <div class="flex items-center justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-4 py-3">
            <span class="text-[var(--is-text-secondary)]">免费用户月度面试配额</span>
            <strong class="font-mono text-sm">{{ overview?.platform?.freeMonthlyInterviews ?? 1 }} 次 / 月</strong>
          </div>
          <div class="flex items-center justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-4 py-3">
            <span class="text-[var(--is-text-secondary)]">VIP 会员月度面试配额</span>
            <strong class="font-mono text-sm text-amber-600 dark:text-amber-400">
              {{ overview?.platform?.memberMonthlyInterviews ?? 3 }} 次 / 月
            </strong>
          </div>
          <div class="flex items-center justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-4 py-3">
            <span class="text-[var(--is-text-secondary)]">自助注册赠送会员天数</span>
            <strong class="font-mono text-sm text-emerald-600 dark:text-emerald-400">
              {{ overview?.platform?.registrationGiftDays ?? 30 }} 天
            </strong>
          </div>
          <div class="flex items-center justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-4 py-3">
            <span class="text-[var(--is-text-secondary)]">模拟支付收银台开关</span>
            <span
              class="rounded-full px-2.5 py-0.5 text-[11px] font-bold"
              :class="
                overview?.platform?.mockPaymentEnabled
                  ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                  : 'bg-slate-500/15 text-slate-600 dark:text-slate-300'
              "
            >
              {{ overview?.platform?.mockPaymentEnabled ? '已启用 (MOCK)' : '已关闭' }}
            </span>
          </div>
        </div>
      </GlassCard>

      <!-- 最近操作流 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-4 rounded-3xl p-5 sm:p-6"
        data-testid="overview-recent-ops"
      >
        <div class="flex items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <FileClock :size="17" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
            <h2 class="m-0 font-display text-base font-bold">最近管理员写操作流</h2>
          </div>
          <button
            type="button"
            class="is-nav-pill"
            @click="router.push('/admin/audit-logs')"
          >
            全部审计记录
          </button>
        </div>

        <div v-if="overview?.recentOperations?.length" class="space-y-2.5">
          <div
            v-for="log in overview.recentOperations"
            :key="log.id"
            class="flex flex-col justify-between gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-4 py-3 text-xs sm:flex-row sm:items-center"
          >
            <div class="min-w-0 space-y-1">
              <div class="flex flex-wrap items-center gap-2">
                <span class="rounded-full px-2 py-0.5 text-[10px] font-bold" :class="actionBadgeClass(log.action)">
                  {{ log.action }}
                </span>
                <span class="font-mono text-[11px] font-semibold text-[var(--is-text-secondary)]">
                  {{ log.resourceType }}{{ log.resourceId ? `#${log.resourceId}` : '' }}
                </span>
                <strong class="truncate text-[var(--is-text-primary)]">{{ log.description }}</strong>
              </div>
              <div class="text-[11px] text-[var(--is-text-muted)]">
                操作人：{{ log.adminAccount }} · {{ formatDateTime(log.createdAt) }}
              </div>
            </div>

            <div class="flex shrink-0 items-center gap-2">
              <span class="font-mono text-[11px] text-[var(--is-text-muted)]">{{ log.durationMs }}ms</span>
              <span
                class="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-bold"
                :class="
                  log.resultStatus === 'SUCCESS'
                    ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                    : 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
                "
              >
                <AlertTriangle v-if="log.resultStatus === 'FAILED'" :size="10" aria-hidden="true" />
                <span>{{ log.resultStatus }}</span>
              </span>
            </div>
          </div>
        </div>

        <p v-else class="m-0 py-8 text-center text-xs text-[var(--is-text-muted)]">
          暂无最近管理员写操作记录。
        </p>
      </GlassCard>
    </div>
  </section>
</template>
