<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  GlassButton,
  GlassCard,
  GlassSlideToConfirm,
  toast,
} from '@thegw/liquidglass-vue'
import {
  AlertCircle,
  ArrowRight,
  Check,
  Clock,
  Crown,
  Gift,
  LockOpen,
  Receipt,
  ShieldCheck,
  Sparkles,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import {
  createMembershipOrder,
  getMembershipStatus,
  mockPayMembershipOrder,
} from '@/api/membership'
import type { MembershipOrder, MembershipStatus } from '@/api/types'
import QuotaRingSvg from '@/components/charts/QuotaRingSvg.vue'
import { sweepAdapter } from '@/composables/useSweepNavigation'
import { dispatchGlassRefreshNow, useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'
import { usePracticeLocalStore } from '@/stores/practiceLocal'

const VIP_SWEEP_COLORS = ['#92400e', '#d97706', '#fbbf24', '#fef3c7'] as const

const router = useRouter()
const auth = useAuthStore()
const appearance = useAppearanceStore()
const practiceLocal = usePracticeLocalStore()

const loading = ref(true)
const creatingOrder = ref(false)
const membership = ref<MembershipStatus | null>(null)
const pendingOrder = ref<MembershipOrder | null>(null)
const checkoutCardRef = ref<HTMLElement | null>(null)

const formattedPrice = computed(() => {
  const fen = membership.value?.priceFen ?? 1990
  return (fen / 100).toFixed(2)
})

const identityHeadline = computed(() => {
  if (membership.value?.unlimited || auth.isAdmin) {
    return {
      tag: 'ADMIN 超级权限',
      title: '管理员尊享全站无限额度与题库权限',
      desc: '无需开通付费套餐，已自动拥有不限次 AI 模拟面试与全部 VIP 专享题库访问权。',
      tone: 'border-sky-500/35 bg-sky-500/14 text-sky-700 dark:text-sky-300',
    }
  }
  if (membership.value?.memberActive) {
    return {
      tag: 'VIP 会员生效中',
      title: `面试星 VIP 会员 · 有效期至 ${formatDateTime(membership.value.memberExpireAt)}`,
      desc: `当前享有每月 ${membership.value.memberMonthlyInterviews || 3} 次 AI 深度模拟面试与全站 VIP 专享题库解锁权益，续费将在现有到期时间上顺延累加。`,
      tone: 'border-amber-500/40 bg-amber-500/15 text-amber-700 dark:text-amber-300',
    }
  }
  return {
    tag: '免费基础版',
    title: '当前为免费体验账号（每月 1 次 AI 面试）',
    desc: '升级 VIP 会员可立即提升至每月 3 次深度模拟面试，并解锁全部大厂高阶 VIP 专享题库与题目解析。',
    tone: 'border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] text-[var(--is-text-secondary)]',
  }
})

function formatDateTime(iso?: string): string {
  if (!iso) return '—'
  const normalized = iso.replace('T', ' ')
  return normalized.length > 16 ? normalized.slice(0, 16) : normalized
}

function formatFen(fen: number): string {
  return (fen / 100).toFixed(2)
}

async function loadStatus() {
  loading.value = true
  try {
    membership.value = await getMembershipStatus()
  } catch (err) {
    toast({
      title: '获取会员状态失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    loading.value = false
  }
}

async function handleCreateOrder() {
  if (creatingOrder.value) return
  if (membership.value && !membership.value.mockPaymentEnabled) {
    toast({
      title: '当前环境已关闭模拟支付',
      description: '生产环境支付网关（微信支付 / 支付宝）接入前已安全禁用模拟扣款。',
      type: 'error',
    })
    return
  }

  creatingOrder.value = true
  try {
    const planCode = membership.value?.planCode || 'monthly'
    const order = await createMembershipOrder(planCode)
    pendingOrder.value = order

    practiceLocal.recordOrder({
      orderNo: order.orderNo,
      planName: order.planName || membership.value?.planName || '月度 VIP 会员',
      amountFen: order.amountFen,
      status: order.status === 'PAID' ? 'PAID' : 'PENDING',
      createdAt: order.createdAt || new Date().toISOString(),
    })

    toast({
      title: '会员订单已创建',
      description: `订单号 ${order.orderNo}，请右滑下方确认轨完成模拟支付。`,
      type: 'success',
    })
  } catch (err) {
    toast({
      title: '创建订单失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    creatingOrder.value = false
  }
}

function resumeLocalPendingOrder(orderNo: string, planName: string, amountFen: number) {
  if (membership.value && !membership.value.mockPaymentEnabled) return
  pendingOrder.value = {
    orderNo,
    planCode: membership.value?.planCode || 'monthly',
    planName,
    amountFen,
    durationDays: membership.value?.durationDays ?? 30,
    channel: 'MOCK',
    status: 'PENDING',
  }
}

async function handleSlideMockPay() {
  const order = pendingOrder.value
  if (!order) return

  const updatedStatus = await mockPayMembershipOrder(order.orderNo)

  const applyUnlockState = async () => {
    membership.value = updatedStatus
    pendingOrder.value = null
    practiceLocal.recordOrder({
      orderNo: order.orderNo,
      planName: order.planName || updatedStatus.planName || '月度 VIP 会员',
      amountFen: order.amountFen,
      status: 'PAID',
      createdAt: order.createdAt || new Date().toISOString(),
    })
    await auth.hydrateUser(true)
    await nextTick()
    dispatchGlassRefreshNow()
  }

  if (!appearance.reducedMotion && checkoutCardRef.value) {
    const started = sweepAdapter.run({
      at: {
        x: window.innerWidth / 2,
        y: window.innerHeight / 2,
      },
      from: 'center',
      colors: VIP_SWEEP_COLORS,
      work: Promise.resolve(),
      change: applyUnlockState,
    })
    if (!started) {
      await applyUnlockState()
    }
  } else {
    await applyUnlockState()
  }

  toast({
    title: 'VIP 会员权益已解锁生效',
    description: `月度 AI 面试额度已刷新，有效期至 ${formatDateTime(updatedStatus.memberExpireAt)}。`,
    type: 'success',
  })
}

function handleSlidePayError(err: unknown) {
  toast({
    title: '模拟支付未完成',
    description: err instanceof ApiError ? err.message : '请检查订单或模拟支付开关状态',
    type: 'error',
  })
}

onMounted(() => {
  void loadStatus()
})
</script>

<template>
  <section class="mx-auto max-w-6xl space-y-6 pb-10">
    <!-- 顶部会员身份与当月真实额度环 -->
    <div class="grid gap-6 lg:grid-cols-[1.35fr_0.65fr]">
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-5 rounded-3xl p-6 sm:p-8"
        data-testid="membership-hero-card"
      >
        <div class="space-y-3">
          <div class="flex flex-wrap items-center gap-2">
            <span
              class="inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-bold"
              :class="identityHeadline.tone"
              data-testid="membership-status-badge"
            >
              <Crown :size="13" aria-hidden="true" />
              <span>{{ identityHeadline.tag }}</span>
            </span>

            <span class="inline-flex items-center gap-1 rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-2.5 py-0.5 text-xs text-[var(--is-text-secondary)]">
              <Gift :size="12" class="text-amber-500" aria-hidden="true" />
              <span>新用户自主注册立赠 30 天会员体验</span>
            </span>
          </div>

          <h1 class="m-0 font-display text-2xl font-extrabold tracking-tight sm:text-3xl">
            {{ identityHeadline.title }}
          </h1>
          <p class="m-0 text-sm leading-relaxed text-[var(--is-text-secondary)]">
            {{ identityHeadline.desc }}
          </p>
        </div>

        <div class="flex flex-wrap items-center gap-3 pt-1">
          <GlassButton
            type="button"
            material="tinted"
            size="md"
            class="bg-[var(--is-accent-primary)] text-white"
            @click="router.push('/interviews/new')"
          >
            前往 AI 面试筹备舱
            <template #icon><ArrowRight :size="15" aria-hidden="true" /></template>
          </GlassButton>

          <button
            type="button"
            class="is-nav-pill"
            @click="router.push('/banks')"
          >
            浏览 VIP 专享题库
          </button>
        </div>
      </GlassCard>

      <!-- 右侧当月面试额度环 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex items-center justify-between gap-4 rounded-3xl p-6"
        data-testid="membership-quota-card"
      >
        <div class="space-y-2">
          <div class="text-xs font-semibold text-[var(--is-accent-cyan)]">
            {{ membership?.usageMonth || '当月' }} AI 面试配额
          </div>
          <div class="font-display text-xl font-extrabold">
            <template v-if="membership?.unlimited">管理员不限次数</template>
            <template v-else-if="membership">
              剩余 {{ membership.monthlyInterviewRemaining }} / {{ membership.monthlyInterviewLimit }} 次
            </template>
            <template v-else>同步配额中…</template>
          </div>
          <p class="m-0 text-xs leading-relaxed text-[var(--is-text-muted)]">
            <template v-if="membership?.unlimited">不计入普通月度配额池。</template>
            <template v-else-if="membership">
              本月已使用 {{ membership.monthlyInterviewUsed }} 次；额度按自然月自动重置。
            </template>
          </p>
        </div>

        <QuotaRingSvg
          :used="membership?.monthlyInterviewUsed ?? 0"
          :limit="membership?.monthlyInterviewLimit ?? 1"
          :unlimited="Boolean(membership?.unlimited)"
          :size="104"
        />
      </GlassCard>
    </div>

    <!-- 模拟支付关闭提示（当后端 mockPaymentEnabled = false 时显式告知） -->
    <div
      v-if="membership && !membership.mockPaymentEnabled"
      role="status"
      class="flex items-start gap-3 rounded-2xl border border-amber-500/35 bg-amber-500/12 px-4 py-3.5 text-xs text-amber-900 dark:text-amber-100"
      data-testid="mock-payment-disabled-banner"
    >
      <AlertCircle :size="16" class="mt-0.5 shrink-0 text-amber-600 dark:text-amber-300" aria-hidden="true" />
      <div>
        <strong class="font-bold">当前环境已关闭模拟支付通道：</strong>
        <span>服务端配置 <code class="font-mono">mockPaymentEnabled = false</code>，在正式接入微信支付 / 支付宝收银台前暂停在线自助模拟结算。</span>
      </div>
    </div>

    <!-- 活动收银台卡片（创建订单后展开 GlassSlideToConfirm 右滑模拟支付 + sweepPage 解锁） -->
    <div v-if="pendingOrder" ref="checkoutCardRef">
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-5 rounded-3xl border border-amber-500/40 p-6 sm:p-7"
        data-testid="mock-checkout-card"
      >
        <div class="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
          <div class="space-y-1">
            <div class="flex items-center gap-2">
              <LockOpen :size="16" class="text-amber-500" aria-hidden="true" />
              <h2 class="m-0 font-display text-lg font-bold">会员订单待确认支付</h2>
            </div>
            <p class="m-0 text-xs text-[var(--is-text-secondary)]">
              订单号：<code class="font-mono font-semibold" data-testid="checkout-order-no">{{ pendingOrder.orderNo }}</code>
              · 套餐：{{ pendingOrder.planName }}（+{{ pendingOrder.durationDays }} 天）
            </p>
          </div>

          <div class="font-display text-2xl font-extrabold text-amber-600 dark:text-amber-400 tabular-nums">
            ¥{{ formatFen(pendingOrder.amountFen) }}
          </div>
        </div>

        <!-- 支付渠道选择（真实模拟通道 + 微信/支付宝即将上线预览） -->
        <div class="grid gap-3 sm:grid-cols-3">
          <div class="flex items-center justify-between rounded-2xl border border-amber-500/45 bg-amber-500/12 px-4 py-3 text-xs font-bold">
            <span>模拟收银台（联调直通）</span>
            <span class="rounded-full bg-amber-600 px-2 py-0.5 text-[10px] text-white">当前可用</span>
          </div>
          <div class="flex items-center justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-4 py-3 text-xs text-[var(--is-text-muted)] opacity-70">
            <span>微信支付 Native</span>
            <span class="text-[10px]">待后端接入</span>
          </div>
          <div class="flex items-center justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-4 py-3 text-xs text-[var(--is-text-muted)] opacity-70">
            <span>支付宝当面付</span>
            <span class="text-[10px]">待后端接入</span>
          </div>
        </div>

        <div class="space-y-2">
          <GlassSlideToConfirm
            label="右滑到底完成模拟支付并立即解锁 VIP 权益"
            pending-label="正在核销订单并同步会员有效期…"
            success-label="支付成功，VIP 权益已激活！"
            error-label="支付失败，请重试"
            size="lg"
            :reset-after="0"
            fill-class-name="bg-amber-600 text-white"
            :on-confirm="handleSlideMockPay"
            :on-confirm-error="handleSlidePayError"
          />
          <div class="flex justify-end">
            <button
              type="button"
              class="cursor-pointer border-0 bg-transparent p-0 text-xs text-[var(--is-text-muted)] hover:underline"
              @click="pendingOrder = null"
            >
              暂不支付，稍后在下方本地订单记录继续
            </button>
          </div>
        </div>
      </GlassCard>
    </div>

    <!-- 免费版 vs VIP 专享版权益对比双栏 -->
    <div class="grid gap-6 md:grid-cols-2">
      <!-- 免费基础版 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-6 rounded-3xl p-6 sm:p-7"
      >
        <div class="space-y-4">
          <div class="space-y-1">
            <span class="text-xs font-bold uppercase tracking-wider text-[var(--is-text-muted)]">
              Free Starter
            </span>
            <h2 class="m-0 font-display text-xl font-extrabold">免费基础版</h2>
            <div class="pt-1 font-display text-3xl font-extrabold tabular-nums">
              ¥0.00 <span class="text-xs font-normal text-[var(--is-text-muted)]">/ 永久</span>
            </div>
          </div>

          <ul class="m-0 list-none space-y-2.5 p-0 text-xs sm:text-sm">
            <li class="flex items-center gap-2.5">
              <Check :size="15" class="shrink-0 text-emerald-500" aria-hidden="true" />
              <span>每月 <strong>1 次</strong> 完整 8 阶段 AI 技术模拟面试</span>
            </li>
            <li class="flex items-center gap-2.5">
              <Check :size="15" class="shrink-0 text-emerald-500" aria-hidden="true" />
              <span>全部公开官方题库浏览与沉浸刷题</span>
            </li>
            <li class="flex items-center gap-2.5">
              <Check :size="15" class="shrink-0 text-emerald-500" aria-hidden="true" />
              <span>自建私人题库与 PDF / DOCX / MD 智能导入</span>
            </li>
            <li class="flex items-center gap-2.5">
              <Check :size="15" class="shrink-0 text-emerald-500" aria-hidden="true" />
              <span>365 天签到热力图、薄弱点追踪与评估报告导出</span>
            </li>
          </ul>
        </div>

        <div class="border-t border-[var(--is-border-subtle)] pt-4 text-xs text-[var(--is-text-muted)]">
          注册即默认享有基础版全部能力（新注册额外获赠 30 天 VIP 体验）。
        </div>
      </GlassCard>

      <!-- VIP 会员版 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-6 rounded-3xl border border-amber-500/35 p-6 sm:p-7"
        data-testid="vip-plan-card"
      >
        <div class="space-y-4">
          <div class="flex items-start justify-between gap-3">
            <div class="space-y-1">
              <span class="inline-flex items-center gap-1 text-xs font-bold text-amber-600 dark:text-amber-400">
                <Sparkles :size="13" aria-hidden="true" />
                <span>Recommended · 高频冲刺首选</span>
              </span>
              <h2 class="m-0 font-display text-xl font-extrabold">
                {{ membership?.planName || '面试星月度 VIP 会员' }}
              </h2>
              <div class="pt-1 font-display text-3xl font-extrabold text-amber-600 dark:text-amber-400 tabular-nums">
                ¥{{ formattedPrice }}
                <span class="text-xs font-normal text-[var(--is-text-muted)]">
                  / {{ membership?.durationDays ?? 30 }} 天
                </span>
              </div>
            </div>

            <ShieldCheck :size="24" class="shrink-0 text-amber-500" aria-hidden="true" />
          </div>

          <ul class="m-0 list-none space-y-2.5 p-0 text-xs sm:text-sm">
            <li class="flex items-center gap-2.5">
              <Check :size="15" class="shrink-0 text-amber-500" aria-hidden="true" />
              <span>
                每月提升至 <strong>{{ membership?.memberMonthlyInterviews ?? 3 }} 次</strong> AI 深度模拟面试配额
              </span>
            </li>
            <li class="flex items-center gap-2.5">
              <Check :size="15" class="shrink-0 text-amber-500" aria-hidden="true" />
              <span>解锁全站所有 <strong>VIP 专享</strong> 官方高阶题库与深度解析</span>
            </li>
            <li class="flex items-center gap-2.5">
              <Check :size="15" class="shrink-0 text-amber-500" aria-hidden="true" />
              <span>AI 面试筹备支持勾选 VIP 专享题库纳入 Milvus + BM25 混合召回</span>
            </li>
            <li class="flex items-center gap-2.5">
              <Check :size="15" class="shrink-0 text-amber-500" aria-hidden="true" />
              <span>多次续期自动在剩余有效时长上顺延叠加，绝不浪费天数</span>
            </li>
          </ul>
        </div>

        <div class="border-t border-[var(--is-border-subtle)] pt-4">
          <GlassButton
            type="button"
            material="tinted"
            size="lg"
            :disabled="loading || creatingOrder || Boolean(membership && !membership.mockPaymentEnabled)"
            class="w-full justify-center bg-amber-600 text-white"
            data-testid="create-vip-order-btn"
            @click="handleCreateOrder"
          >
            {{
              membership && !membership.mockPaymentEnabled
                ? '模拟支付已关闭'
                : creatingOrder
                  ? '正在创建会员订单…'
                  : membership?.memberActive
                    ? `立即续期 +${membership?.durationDays ?? 30} 天`
                    : '立即开通 VIP 会员'
            }}
            <template #icon><Crown :size="16" aria-hidden="true" /></template>
          </GlassButton>
        </div>
      </GlassCard>
    </div>

    <!-- E7 前端先行扩展：本地订单历史记录面板 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-4 rounded-3xl p-6"
      data-testid="local-order-history-card"
    >
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <Receipt :size="17" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <h2 class="m-0 font-display text-base font-bold">本机订单记录</h2>
        </div>
        <span class="rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-2.5 py-0.5 text-[11px] font-medium text-[var(--is-text-muted)]">
          本地持久化记录 · 待 billing-service 订单列表接口适配
        </span>
      </div>

      <div v-if="practiceLocal.bucket.orders.length" class="space-y-2.5">
        <div
          v-for="ord in practiceLocal.bucket.orders"
          :key="ord.orderNo"
          class="flex flex-col justify-between gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-4 py-3 text-xs sm:flex-row sm:items-center"
        >
          <div class="space-y-0.5">
            <div class="flex flex-wrap items-center gap-2">
              <strong class="text-[var(--is-text-primary)]">{{ ord.planName }}</strong>
              <code class="font-mono text-[11px] text-[var(--is-text-muted)]">{{ ord.orderNo }}</code>
            </div>
            <div class="flex items-center gap-1 text-[11px] text-[var(--is-text-muted)]">
              <Clock :size="11" aria-hidden="true" />
              <span>{{ formatDateTime(ord.createdAt) }}</span>
            </div>
          </div>

          <div class="flex items-center gap-3">
            <strong class="font-mono text-sm">¥{{ formatFen(ord.amountFen) }}</strong>
            <span
              class="rounded-full px-2.5 py-0.5 text-[11px] font-bold"
              :class="
                ord.status === 'PAID'
                  ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                  : 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
              "
            >
              {{ ord.status === 'PAID' ? '已支付' : '待支付' }}
            </span>
            <button
              v-if="ord.status === 'PENDING' && (!membership || membership.mockPaymentEnabled)"
              type="button"
              class="is-nav-pill"
              @click="resumeLocalPendingOrder(ord.orderNo, ord.planName, ord.amountFen)"
            >
              继续支付
            </button>
          </div>
        </div>
      </div>

      <p v-else class="m-0 text-xs text-[var(--is-text-muted)]">
        当前浏览器尚未发起过会员订单；创建订单后将在此处保留订单流水号与支付状态。
      </p>
    </GlassCard>
  </section>
</template>
