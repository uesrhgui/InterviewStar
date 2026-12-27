<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  GlassBadge,
  GlassButton,
  GlassCard,
  GlassCarousel,
  GlassInput,
  GlassTabs,
  GlassThinkingOrbs,
  toast,
  type ThinkingOrbState,
} from '@thegw/liquidglass-vue'
import { ArrowRight, Gift, Lock, ShieldCheck, Sparkles, UserRound } from 'lucide-vue-next'
import * as authApi from '@/api/auth'
import { ApiError } from '@/api/client'
import { LOGIN_SWEEP_COLORS, useSweepNavigation } from '@/composables/useSweepNavigation'
import { useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const auth = useAuthStore()
const appearance = useAppearanceStore()
const { navigateWithSweep } = useSweepNavigation()

const mode = ref<string | null>('login')
const userAccount = ref('')
const userPassword = ref('')
const checkPassword = ref('')
const submitting = ref(false)
const submitBtnWrap = ref<HTMLElement | null>(null)
const currentSlide = ref(0)

const orbStates: readonly { state: ThinkingOrbState; label: string; color: string }[] = [
  { state: 'thinking', label: '深度解析 JD 与简历画像…', color: '#1463df' },
  { state: 'searching', label: 'Milvus + BM25 混合召回考题…', color: '#0b99b8' },
  { state: 'planning', label: '动态规划 8 阶段面试追问路径…', color: '#0d9488' },
  { state: 'solving', label: '多维度实时评分与要点核验…', color: '#d97706' },
  { state: 'writing', label: '生成评估报告与靶向复习计划…', color: '#4f46e5' },
]

const orbIndex = ref(0)
const currentOrb = computed(() => orbStates[orbIndex.value] ?? orbStates[0]!)
let orbTimer: number | undefined

const showcaseSlides = [
  {
    id: 'rag',
    label: '双路混合检索',
    tag: 'RAG 引擎',
    title: '上传 PDF / DOCX / Markdown，AI 自动沉淀为结构化题库',
    detail: '支持官方精选题库与个人私有题库，Milvus 向量与 BM25 词法双路召回并结合权限复核。',
  },
  {
    id: 'interview',
    label: '实时模拟面试',
    tag: '8 阶段编排',
    title: '像真人技术总监一样层层追问，实时打分并定位知识盲区',
    detail: '一次性 WebSocket 安全票据建连，支持 10 分钟断线重连，绝不伪造参考答案与评分。',
  },
  {
    id: 'growth',
    label: '长期成长闭环',
    tag: '成长档案',
    title: '每次面试自动沉淀薄弱点、能力雷达图与 365 天打卡轨迹',
    detail: '一键导出完整 Markdown 复盘档案，配合前端刷题掌握度与笔记打造持续提分闭环。',
  },
] as const

const modeTabs = [
  { value: 'login', label: '账号登录' },
  { value: 'register', label: '免费注册' },
] as const

const isRegister = computed(() => mode.value === 'register')
const invalidField = ref<'account' | 'password' | 'confirm' | null>(null)

watch([mode, userAccount, userPassword, checkPassword], () => {
  if (invalidField.value) invalidField.value = null
})

function reportValidationError(field: 'account' | 'password' | 'confirm', message: string) {
  invalidField.value = field
  toast({
    title: isRegister.value ? '注册信息不完整' : '登录校验未通过',
    description: message,
    type: 'error',
  })
}

function resolveRedirectTarget(): string {
  const raw = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  return raw.startsWith('/') && raw !== '/login' ? raw : '/'
}

async function handleSubmit() {
  invalidField.value = null
  const account = userAccount.value.trim()
  const password = userPassword.value

  if (account.length < 4) {
    reportValidationError('account', '账号长度不能少于 4 个字符')
    return
  }
  if (password.length < 8) {
    reportValidationError('password', '密码长度不能少于 8 位')
    return
  }
  if (new TextEncoder().encode(password).length > 72) {
    reportValidationError('password', '密码长度超出 72 字节限制')
    return
  }
  if (isRegister.value && password !== checkPassword.value) {
    reportValidationError('confirm', '两次输入的密码不一致')
    return
  }

  submitting.value = true
  try {
    if (isRegister.value) {
      await authApi.register(account, password, checkPassword.value)
      toast({
        title: '注册成功，已赠送 30 天会员体验',
        description: '已为你保留账号，请点击登录以光波扫幕进入工作台。',
        type: 'success',
      })
      mode.value = 'login'
      checkPassword.value = ''
      return
    }

    const targetPath = resolveRedirectTarget()
    const triggerEl = submitBtnWrap.value?.querySelector('button') ?? submitBtnWrap.value
    const loginPromise = auth.loginWithPassword(account, password)

    await navigateWithSweep(targetPath, {
      trigger: triggerEl,
      from: 'center',
      colors: LOGIN_SWEEP_COLORS,
      work: loginPromise,
    })

    const welcomeName = auth.displayName
    window.setTimeout(() => {
      toast({
        title: `欢迎回来，${welcomeName}`,
        description: '已为你同步求职工作台与最新额度状态。',
        type: 'success',
      })
    }, 650)
  } catch (error) {
    const message =
      error instanceof ApiError
        ? `${error.message}${error.traceId ? `（${error.traceId.slice(0, 8)}）` : ''}`
        : error instanceof Error
          ? error.message
          : '操作失败，请稍后重试'
    toast({
      title: isRegister.value ? '注册失败' : '登录失败',
      description: message,
      type: 'error',
    })
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  if (!appearance.reducedMotion) {
    orbTimer = window.setInterval(() => {
      orbIndex.value = (orbIndex.value + 1) % orbStates.length
    }, 3600)
  }
})

onUnmounted(() => {
  if (orbTimer) {
    window.clearInterval(orbTimer)
  }
})
</script>

<template>
  <section class="mx-auto grid w-full max-w-6xl items-stretch gap-7 lg:grid-cols-[1.12fr_0.88fr]">
    <!-- 左侧品牌与光学演示舞台 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="flex flex-col justify-between gap-6 rounded-3xl p-6 text-[var(--is-text-primary)] sm:p-8"
    >
      <div class="space-y-5">
        <div class="flex flex-wrap items-center gap-2.5">
          <GlassBadge
            text="AI 模拟面试 · 智能题库"
            :speed="0.28"
            class="bg-[var(--is-accent-primary)] text-white"
          />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-3 py-1 text-xs font-medium text-[var(--is-text-secondary)]"
          >
            <Gift :size="13" class="text-[var(--is-accent-coral)]" aria-hidden="true" />
            新用户注册即赠 30 天会员体验
          </span>
        </div>

        <div class="space-y-2.5">
          <h1 class="m-0 font-display text-3xl font-extrabold leading-tight sm:text-4xl">
            把每一次刷题与模拟面试，
            <span class="text-[var(--is-accent-primary)]">沉淀为可复盘的胜率</span>
          </h1>
          <p class="m-0 max-w-xl text-sm leading-relaxed text-[var(--is-text-secondary)]">
            InterviewStar 面试星融合分布式微服务架构与双路混合 RAG 检索引擎，在全液态光学交互工作台中陪你完成从题库积累、AI 追问演练到薄弱点定向击破的完整闭环。
          </p>
        </div>

        <!-- AI Agent 思考球实时交互预览 -->
        <div
          class="flex flex-col items-center gap-4 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] p-5 sm:flex-row sm:items-center"
        >
          <button
            type="button"
            class="shrink-0 cursor-pointer border-0 bg-transparent p-1 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[var(--is-accent-primary)]"
            aria-label="切换 AI 面试官思考球状态"
            @click="orbIndex = (orbIndex + 1) % orbStates.length"
          >
            <GlassThinkingOrbs
              :state="currentOrb.state"
              :size="68"
              :color="currentOrb.color"
              :paused="appearance.reducedMotion"
            />
          </button>
          <div class="space-y-1 text-center sm:text-left">
            <div class="flex items-center justify-center gap-2 sm:justify-start">
              <Sparkles :size="14" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
              <span class="text-xs font-semibold uppercase tracking-wider text-[var(--is-text-muted)]">
                AI Interviewer · {{ currentOrb.state }}
              </span>
            </div>
            <p class="m-0 text-sm font-semibold">{{ currentOrb.label }}</p>
            <p class="m-0 text-xs text-[var(--is-text-muted)]">
              点击粒子球可预览面试官的不同思考与检索态
            </p>
          </div>
        </div>
      </div>

      <!-- 核心能力轮播：100% 宽度居中展示，左右留出箭头安全间距避免遮挡文字与偏置 -->
      <div class="pt-1">
        <GlassCarousel
          v-model="currentSlide"
          :items="showcaseSlides"
          label="InterviewStar 核心能力展示"
          :height="156"
          slide-size="100%"
          :fade="false"
          :loop="true"
          :autoplay="!appearance.reducedMotion"
          :interval="5200"
          :labels="{ previous: '上一条', next: '下一条', pages: '能力页码' }"
        >
          <template #default="{ item }">
            <div class="h-full px-11 sm:px-13">
              <div
                class="flex h-full flex-col justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-4 py-3.5 text-[var(--is-text-primary)] sm:px-5 sm:py-4"
              >
                <div class="flex items-center justify-between gap-2">
                  <span class="text-xs font-semibold text-[var(--is-accent-primary)]">
                    {{ item.tag }}
                  </span>
                  <span class="text-xs text-[var(--is-text-muted)]">{{ item.label }}</span>
                </div>
                <h2 class="m-0 text-sm font-bold leading-snug text-[var(--is-text-primary)] sm:text-base">
                  {{ item.title }}
                </h2>
                <p class="m-0 text-xs leading-relaxed text-[var(--is-text-secondary)]">
                  {{ item.detail }}
                </p>
              </div>
            </div>
          </template>
        </GlassCarousel>
      </div>
    </GlassCard>

    <!-- 右侧登录 / 注册玻璃表单卡片 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="rounded-3xl p-6 text-[var(--is-text-primary)] sm:p-8"
    >
      <div class="space-y-6">
        <div class="space-y-2">
          <div class="flex items-center justify-between gap-3">
            <h2 class="m-0 font-display text-2xl font-bold">
              {{ isRegister ? '创建你的求职账号' : '欢迎回到面试星' }}
            </h2>
            <ShieldCheck :size="20" class="text-[var(--is-accent-teal)]" aria-hidden="true" />
          </div>
          <p class="m-0 text-xs text-[var(--is-text-secondary)]">
            {{
              isRegister
                ? '注册成功自动开启 30 天会员体验，立刻解锁每月 3 次 AI 面试与专享题库。'
                : '登录成功后将通过光学扫幕转场直接进入你的个人求职工作台。'
            }}
          </p>
        </div>

        <GlassTabs
          v-model="mode"
          :options="modeTabs"
          label="切换登录或注册"
          size="md"
          data-testid="auth-mode-tabs"
        />

        <form class="space-y-4" @submit.prevent="handleSubmit">
          <GlassInput
            v-model="userAccount"
            name="userAccount"
            label="账号"
            placeholder="请输入账号（至少 4 位字符）"
            :shake="invalidField === 'account'"
            clearable
            clear-label="清空账号"
            required
            data-testid="login-account-input"
          >
            <template #start><UserRound :size="16" aria-hidden="true" /></template>
          </GlassInput>

          <GlassInput
            v-model="userPassword"
            name="userPassword"
            type="password"
            label="密码"
            placeholder="请输入密码（至少 8 位）"
            :shake="invalidField === 'password'"
            clearable
            clear-label="清空密码"
            required
            data-testid="login-password-input"
          >
            <template #start><Lock :size="16" aria-hidden="true" /></template>
          </GlassInput>

          <GlassInput
            v-if="isRegister"
            v-model="checkPassword"
            name="checkPassword"
            type="password"
            label="确认密码"
            placeholder="请再次输入密码"
            :shake="invalidField === 'confirm'"
            clearable
            clear-label="清空确认密码"
            required
            data-testid="register-confirm-input"
          >
            <template #start><Lock :size="16" aria-hidden="true" /></template>
          </GlassInput>

          <div ref="submitBtnWrap" class="pt-3">
            <GlassButton
              type="submit"
              material="tinted"
              size="lg"
              :disabled="submitting"
              class="w-full justify-center bg-[var(--is-accent-primary)] text-white"
              data-testid="auth-submit-btn"
            >
              {{
                submitting
                  ? isRegister
                    ? '正在创建账号…'
                    : '正在进入工作台…'
                  : isRegister
                    ? '注册并领取 30 天会员体验'
                    : '登录并扫幕进入工作台'
              }}
              <template #icon><ArrowRight :size="16" aria-hidden="true" /></template>
            </GlassButton>
          </div>
        </form>

        <div
          class="flex items-center justify-between border-t border-[var(--is-border-subtle)] pt-4 text-xs text-[var(--is-text-muted)]"
        >
          <span>JWT 实时鉴权 · Redis 注销黑名单保护</span>
          <span>右上角可体验黑夜/白天扫幕切换</span>
        </div>
      </div>
    </GlassCard>
  </section>
</template>
