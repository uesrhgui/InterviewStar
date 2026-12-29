<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  GlassButton,
  GlassCard,
  GlassSheet,
  GlassSlideToConfirm,
  GlassTabs,
  GlassThinkingOrbs,
  toast,
} from '@thegw/liquidglass-vue'
import {
  AlertTriangle,
  ArrowLeft,
  Award,
  BarChart3,
  CheckCircle2,
  Clock,
  FileBarChart2,
  MessageSquareText,
  Mic,
  MicOff,
  Power,
  RefreshCw,
  RotateCcw,
  Send,
  Sparkles,
  Wifi,
  WifiOff,
  XCircle,
} from 'lucide-vue-next'
import EmptyStateCard from '@/components/common/EmptyStateCard.vue'
import MarkdownViewer from '@/components/common/MarkdownViewer.vue'
import { useInterviewSocket } from '@/composables/useInterviewSocket'
import { useSpeechInput } from '@/composables/useSpeechInput'
import { loadInterviewPreference, styleLabelOf } from '@/mocks/interviewPresets'
import { useAppearanceStore } from '@/stores/appearance'
import { INTERVIEW_STAGES, useInterviewStore } from '@/stores/interview'

const route = useRoute()
const router = useRouter()
const appearance = useAppearanceStore()
const store = useInterviewStore()

const interviewId = computed(() => Number(route.params.id))
const localPref = computed(() =>
  Number.isFinite(interviewId.value) ? loadInterviewPreference(interviewId.value) : null,
)

const { canReconnect, remainingReconnectSec, reconnectManual, sendAnswer, quitInterview } =
  useInterviewSocket(interviewId)

const answerDraft = ref('')
const showQuitZone = ref(false)
const sheetOpen = ref(false)
const sheetSnap = ref(0.78)
const sheetTab = ref<string | null>('scores')

// 单题思考计时器
const questionElapsedSec = ref(0)
let questionTimer: number | undefined

const speech = useSpeechInput((finalChunk) => {
  const sep = answerDraft.value && !/\s$/.test(answerDraft.value) ? ' ' : ''
  answerDraft.value = `${answerDraft.value}${sep}${finalChunk}`
})

const currentTurn = computed(() =>
  store.turns.length ? (store.turns[store.turns.length - 1] ?? null) : null,
)

const scoredCount = computed(
  () => store.scores.filter((item) => item.scoreStatus === 'SCORED').length,
)

const hasReportAvailable = computed(() => {
  if (store.reportReady || Boolean(store.report)) return true
  const status = store.session?.status?.toUpperCase()
  if (status === 'FAILED') return scoredCount.value > 0
  if (store.isFailed && scoredCount.value === 0) return false
  if ((store.terminated || status === 'TERMINATED') && scoredCount.value === 0 && !store.complete) {
    return false
  }
  if ((store.interrupted || status === 'INTERRUPTED') && scoredCount.value === 0) {
    return false
  }
  return !store.isFailed
})

const canSubmitAnswer = computed(() => {
  return (
    store.connected &&
    store.waitingForAnswer &&
    !store.answerPending &&
    !store.isFinished &&
    answerDraft.value.trim().length > 0
  )
})

const formattedQuestionTimer = computed(() => {
  const mins = Math.floor(questionElapsedSec.value / 60)
  const secs = questionElapsedSec.value % 60
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
})

const formattedReconnectCountdown = computed(() => {
  const mins = Math.floor(remainingReconnectSec.value / 60)
  const secs = remainingReconnectSec.value % 60
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
})

const batchProgressPercent = computed(() => {
  if (store.progressTotal <= 0) return 0
  return Math.min(100, Math.round((store.progressCurrent / store.progressTotal) * 100))
})

const showAssemblyProgress = computed(
  () => store.stage.startsWith('question_assemble') && store.progressTotal > 0,
)

const finishHeadline = computed(() => {
  if (store.isFailed) {
    const codeHint = store.session?.errorCode ? `（错误标识：${store.session.errorCode}）` : ''
    return {
      tone: 'danger' as const,
      badge: '流程异常闭合',
      title: '面试执行遇到异常并已保护性结束',
      desc: `${store.error || '后端模型调用或编排流程未正常完成'}${codeHint}。请检查后端大模型配置或稍后重新发起模拟面试。`,
    }
  }
  if (store.interrupted || store.session?.status === 'INTERRUPTED') {
    return {
      tone: 'warning' as const,
      badge: '连接超时中断',
      title: '本场模拟面试已中断归档',
      desc: '由于断线超过 10 分钟或服务重启，会话已安全闭合；已完成作答的题目快照仍可在历史档案中查看。',
    }
  }
  if (store.terminated || store.session?.status === 'TERMINATED') {
    return {
      tone: 'warning' as const,
      badge: '主动提前终止',
      title: '已按你的指令提前结束本场面试',
      desc:
        scoredCount.value > 0
          ? '系统已基于你已完成的有效问答生成阶段性评估报告与薄弱点分析。'
          : '本次在未产生有效评分前终止，系统遵循真实性原则不生成虚构评估报告。',
    }
  }
  return {
    tone: 'success' as const,
    badge: '面试圆满完成',
    title: '恭喜完成本场 AI 深度模拟面试',
    desc: '多维度能力雷达图、逐题复盘点评与个性化复习计划已准备就绪。',
  }
})

function resetQuestionTimer(running: boolean) {
  if (questionTimer !== undefined) {
    window.clearInterval(questionTimer)
    questionTimer = undefined
  }
  questionElapsedSec.value = 0
  if (running && typeof window !== 'undefined') {
    questionTimer = window.setInterval(() => {
      questionElapsedSec.value += 1
    }, 1000)
  }
}

watch(
  () => [store.question, store.waitingForAnswer, store.isFinished] as const,
  ([q, waiting, finished]) => {
    if (q && waiting && !finished) {
      resetQuestionTimer(true)
    } else if (finished || !waiting) {
      if (questionTimer !== undefined) {
        window.clearInterval(questionTimer)
        questionTimer = undefined
      }
    }
  },
)

function handleSubmitAnswer() {
  if (!canSubmitAnswer.value) return
  if (speech.isListening.value) {
    speech.stop()
  }
  const ok = sendAnswer(answerDraft.value)
  if (ok) {
    answerDraft.value = ''
    showQuitZone.value = false
  }
}

function handleComposerKeydown(event: KeyboardEvent) {
  if ((event.metaKey || event.ctrlKey) && event.key === 'Enter') {
    event.preventDefault()
    handleSubmitAnswer()
  }
}

async function handleSlideQuit() {
  if (speech.isListening.value) {
    speech.stop()
  }
  try {
    await quitInterview()
    toast({
      title: '已发送提前终止指令',
      description: '正在安全保存已作答记录并汇总结果…',
      type: 'default',
    })
  } catch (err) {
    const msg = err instanceof Error ? err.message : '终止指令发送失败'
    toast({
      title: '无法终止面试',
      description: msg,
      type: 'error',
    })
    throw err
  }
}

function openDrawer(tab: 'scores' | 'timeline') {
  sheetTab.value = tab
  sheetOpen.value = true
}

function scoreToneClass(score: number | null, status: string): string {
  if (status === 'FAILED' || score === null) {
    return 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
  }
  if (score >= 80) return 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
  if (score >= 60) return 'bg-sky-500/15 text-sky-700 dark:text-sky-300'
  return 'bg-amber-500/15 text-amber-700 dark:text-amber-300'
}

function outcomeBadgeClass(tone: 'success' | 'warning' | 'danger'): string {
  if (tone === 'danger') {
    return 'border-rose-500/35 bg-rose-500/15 text-rose-700 dark:text-rose-300'
  }
  if (tone === 'warning') {
    return 'border-amber-500/35 bg-amber-500/15 text-amber-700 dark:text-amber-300'
  }
  return 'border-emerald-500/35 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
}

onUnmounted(() => {
  if (questionTimer !== undefined) {
    window.clearInterval(questionTimer)
  }
})
</script>

<template>
  <section class="mx-auto max-w-5xl space-y-5 pb-10">
    <!-- 顶部沉浸控制条 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="flex flex-wrap items-center gap-2">
        <button
          type="button"
          class="is-nav-pill"
          @click="router.push('/interviews')"
        >
          <ArrowLeft :size="14" aria-hidden="true" />
          <span>面试档案</span>
        </button>

        <span class="rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-3 py-1 text-xs font-bold tabular-nums">
          会话 #{{ interviewId }}
        </span>

        <span
          v-if="store.session?.position || localPref?.role"
          class="hidden rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-3 py-1 text-xs font-medium text-[var(--is-text-secondary)] sm:inline-flex"
        >
          {{ store.session?.position || localPref?.role }}
        </span>

        <span
          v-if="localPref"
          class="hidden rounded-full bg-[color-mix(in_srgb,var(--is-accent-teal)_14%,transparent)] px-2.5 py-1 text-[11px] font-semibold text-[var(--is-accent-teal)] md:inline-flex"
          title="前端本地偏好标记"
        >
          {{ styleLabelOf(localPref.style) }} · 目标 {{ localPref.targetQuestions }} 题
        </span>
      </div>

      <div class="flex items-center gap-2">
        <!-- 连接态胶囊 -->
        <span
          class="inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-semibold"
          :class="
            store.isFailed
              ? 'border-rose-500/35 bg-rose-500/12 text-rose-700 dark:text-rose-300'
              : store.isFinished
                ? 'border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] text-[var(--is-text-secondary)]'
                : store.connected
                  ? 'border-emerald-500/35 bg-emerald-500/12 text-emerald-700 dark:text-emerald-300'
                  : 'border-amber-500/35 bg-amber-500/12 text-amber-700 dark:text-amber-300'
          "
          data-testid="ws-connection-pill"
        >
          <XCircle v-if="store.isFailed" :size="13" aria-hidden="true" />
          <CheckCircle2 v-else-if="store.isFinished" :size="13" aria-hidden="true" />
          <Wifi v-else-if="store.connected" :size="13" aria-hidden="true" />
          <WifiOff v-else :size="13" aria-hidden="true" />
          <span>
            {{
              store.isFailed
                ? '异常闭合'
                : store.isFinished
                  ? '会话已归档'
                  : store.connected
                    ? '实时连线中'
                    : store.connecting
                      ? '安全建连中…'
                      : '连接已断开'
            }}
          </span>
        </span>

        <!-- 打开实时评分抽屉 -->
        <button
          type="button"
          class="is-nav-pill"
          data-testid="open-score-sheet-btn"
          @click="openDrawer('scores')"
        >
          <BarChart3 :size="14" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <span>评分与记录 ({{ store.scores.length }})</span>
        </button>
      </div>
    </div>

    <!-- 404 不存在或越权访问 -->
    <div v-if="store.notFound" class="py-10" data-testid="interview-not-found">
      <EmptyStateCard
        title="未找到该场模拟面试或无访问权限"
        description="该会话可能已被删除，或属于其他账号的私有面试记录。"
        action-label="返回面试档案"
        @action="router.push('/interviews')"
      />
    </div>

    <template v-else>
      <!-- 顶部 8 阶段进度轨玻璃卡 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-3 rounded-3xl p-4 sm:p-5"
        aria-label="AI 面试八阶段进度"
        data-testid="stage-progress-card"
      >
        <div class="grid grid-cols-4 gap-1.5 sm:grid-cols-8">
          <div
            v-for="(item, index) in INTERVIEW_STAGES"
            :key="item.key"
            class="flex flex-col items-center gap-0.5 rounded-xl border px-2 py-2 text-center transition-colors"
            :class="
              store.stage === 'completed' || (store.activeStageIndex >= 0 && index < store.activeStageIndex)
                ? 'border-emerald-500/35 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                : index === store.activeStageIndex
                  ? 'border-[var(--is-accent-primary)] bg-[color-mix(in_srgb,var(--is-accent-primary)_15%,var(--is-surface-paper))] font-bold text-[var(--is-accent-primary)]'
                  : 'border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] text-[var(--is-text-muted)]'
            "
            :data-stage-key="item.key"
          >
            <span class="font-mono text-[10px] opacity-75">0{{ index + 1 }}</span>
            <span class="truncate text-[11px] font-semibold sm:text-xs">{{ item.label }}</span>
          </div>
        </div>

        <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-[var(--is-text-secondary)]">
          <span class="font-medium" data-testid="stage-message-text">
            {{ store.stageMessage || store.orbProfile.label }}
          </span>

          <div class="flex items-center gap-3 tabular-nums">
            <strong v-if="showAssemblyProgress" class="text-[var(--is-accent-primary)]">
              已完成 {{ store.progressCurrent }}/{{ store.progressTotal }}，剩余
              {{ Math.max(0, store.progressTotal - store.progressCurrent) }} 个方向
            </strong>
            <strong v-else-if="store.questionNum > 0 && !store.isFinished" class="text-[var(--is-text-primary)]">
              当前第 {{ store.questionNum }}<template v-if="store.questionTotal > 0"> / {{ store.questionTotal }}</template> 题
            </strong>
            <span v-if="store.averageScore !== null" class="font-semibold text-emerald-600 dark:text-emerald-400">
              当前均分 {{ store.averageScore }}
            </span>
          </div>
        </div>

        <div
          v-if="showAssemblyProgress"
          class="h-1.5 w-full overflow-hidden rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_10%,transparent)]"
        >
          <div
            class="h-full rounded-full bg-[var(--is-accent-primary)] transition-all duration-300"
            :style="{ width: `${batchProgressPercent}%` }"
          />
        </div>
      </GlassCard>

      <!-- 状态提醒横幅：仅在必要时展示，结束态不再重复渲染报错横幅 -->
      <div
        v-if="store.degraded"
        role="status"
        class="flex items-start gap-3 rounded-2xl border border-amber-500/35 bg-amber-500/12 px-4 py-3 text-xs text-amber-800 dark:text-amber-200"
        data-testid="rag-degraded-banner"
      >
        <AlertTriangle :size="16" class="mt-0.5 shrink-0 text-amber-600 dark:text-amber-300" aria-hidden="true" />
        <div>
          <strong class="font-bold">知识库检索已自动降级：</strong>
          <span>题库混合检索当前不可用，已无缝切换为大模型结合你的岗位 JD 与项目简历动态出题，不影响本场面试评分与报告生成。</span>
        </div>
      </div>

      <div
        v-if="store.scoreFailedCount > 0"
        role="status"
        class="flex items-start gap-3 rounded-2xl border border-rose-500/30 bg-rose-500/10 px-4 py-3 text-xs text-rose-700 dark:text-rose-200"
        data-testid="score-failed-banner"
      >
        <XCircle :size="16" class="mt-0.5 shrink-0" aria-hidden="true" />
        <div>
          <strong class="font-bold">真实评分保护提醒：</strong>
          <span>{{ store.lastScoreFailedMessage }}（累计 {{ store.scoreFailedCount }} 次未记录虚构默认分）。</span>
        </div>
      </div>

      <div
        v-if="!store.connected && (!store.connecting || store.reconnecting) && !store.isFinished"
        role="alert"
        class="flex flex-col justify-between gap-3 rounded-2xl border border-amber-500/40 bg-amber-500/12 px-4 py-3.5 text-xs sm:flex-row sm:items-center"
        data-testid="ws-reconnect-banner"
      >
        <div class="space-y-0.5 text-amber-900 dark:text-amber-100">
          <div class="font-bold">
            实时连接暂时中断 · 服务端会话保留倒计时 {{ formattedReconnectCountdown }}
          </div>
          <div class="opacity-85">
            后端在 10 分钟窗口内完整保留你的当前题目与回答队列，点击右侧按钮即可重新签发一次性票据恢复问答。
          </div>
        </div>
        <button
          type="button"
          class="is-nav-pill is-nav-pill--primary shrink-0"
          :disabled="!canReconnect || store.connecting"
          data-testid="manual-reconnect-btn"
          @click="reconnectManual"
        >
          <RefreshCw :size="13" :class="{ 'animate-spin': store.connecting }" aria-hidden="true" />
          <span>{{ store.connecting ? '重连中…' : '立即重新连接' }}</span>
        </button>
      </div>

      <div
        v-if="store.error && !store.isFinished"
        role="alert"
        class="flex items-center gap-2.5 rounded-2xl border border-rose-500/35 bg-rose-500/10 px-4 py-3 text-xs font-medium text-rose-700 dark:text-rose-200"
        data-testid="ws-error-banner"
      >
        <AlertTriangle :size="15" class="shrink-0" aria-hidden="true" />
        <span>{{ store.error }}</span>
      </div>

      <!-- ==================== 进行中模式：AI 面试官出题台 + 候选人作答台 ==================== -->
      <template v-if="!store.isFinished">
        <GlassCard
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          except="[data-glass-host]"
          class="space-y-5 rounded-3xl p-5 sm:p-7"
        >
          <!-- AI 面试官动态粒子思考球头部（严禁给纯球体传 label 属性，避免渲染成横向胶囊挤压溢出） -->
          <div class="flex flex-col justify-between gap-4 border-b border-[var(--is-border-subtle)] pb-4 sm:flex-row sm:items-center">
            <div class="flex items-center gap-4">
              <div
                class="relative grid size-16 shrink-0 place-items-center rounded-2xl border border-[var(--is-border-subtle)] bg-[radial-gradient(circle_at_center,color-mix(in_srgb,var(--is-accent-primary)_14%,transparent),var(--is-surface-paper))]"
                aria-hidden="true"
              >
                <GlassThinkingOrbs
                  :state="store.orbProfile.state"
                  :color="store.orbProfile.color"
                  :size="48"
                  :paused="appearance.reducedMotion"
                />
              </div>

              <div class="min-w-0 space-y-1">
                <div class="flex flex-wrap items-center gap-2">
                  <span class="text-xs font-bold tracking-wide text-[var(--is-accent-primary)]">
                    AI 技术面试官
                  </span>
                  <span
                    class="inline-flex items-center gap-1.5 rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-2.5 py-0.5 text-[11px] font-semibold text-[var(--is-text-secondary)]"
                  >
                    <span
                      class="size-1.5 rounded-full"
                      :style="{ backgroundColor: store.orbProfile.color }"
                    />
                    {{ store.orbProfile.stateBadge }}
                  </span>
                </div>
                <p class="m-0 text-sm font-semibold leading-snug text-[var(--is-text-primary)]">
                  {{ store.orbProfile.label }}
                </p>
              </div>
            </div>

            <!-- 上一题最新评分速览胶囊 -->
            <button
              v-if="store.latestScore"
              type="button"
              class="flex cursor-pointer items-center gap-2.5 self-start rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-3.5 py-2 text-left transition-colors hover:border-[var(--is-accent-primary)] sm:self-center"
              data-testid="latest-score-pill"
              @click="openDrawer('scores')"
            >
              <Award :size="16" class="shrink-0 text-[var(--is-accent-primary)]" aria-hidden="true" />
              <div class="text-xs">
                <div class="font-bold">
                  上一轮评分：
                  <span
                    class="rounded-md px-1.5 py-0.5 font-mono"
                    :class="scoreToneClass(store.latestScore.score, store.latestScore.scoreStatus)"
                  >
                    {{
                      store.latestScore.scoreStatus === 'SCORED' && store.latestScore.score !== null
                        ? `${store.latestScore.score} 分`
                        : '未计分'
                    }}
                  </span>
                </div>
                <div class="max-w-48 truncate text-[11px] text-[var(--is-text-muted)]">
                  {{ store.latestScore.feedback || '点击查看命中与待补强要点' }}
                </div>
              </div>
            </button>
          </div>

          <!-- 当前面试题目 -->
          <div v-if="store.question" class="space-y-3" data-testid="current-question-card">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div class="flex items-center gap-2">
                <span
                  class="inline-flex items-center rounded-full bg-[var(--is-accent-primary)] px-3 py-1 text-xs font-bold text-white shadow-xs"
                >
                  第 {{ store.questionNum || 1 }} 题
                </span>
                <span
                  v-if="currentTurn?.isFollowUp"
                  class="rounded-full bg-amber-500/16 px-2.5 py-1 text-xs font-bold text-amber-700 dark:text-amber-300"
                >
                  深度追问
                </span>
              </div>

              <span
                class="inline-flex items-center gap-1.5 font-mono text-xs text-[var(--is-text-muted)] tabular-nums"
              >
                <Clock :size="13" aria-hidden="true" />
                <span>本题思考 {{ formattedQuestionTimer }}</span>
              </span>
            </div>

            <div class="is-paper-reading p-4 sm:p-6">
              <MarkdownViewer :content="store.question" />
            </div>
          </div>

          <!-- 尚未推送首题时的筹备过渡展示 -->
          <div
            v-else
            class="rounded-2xl border border-dashed border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-5 py-9 text-center"
            data-testid="interview-preparing-placeholder"
          >
            <Sparkles :size="22" class="mx-auto mb-2.5 text-[var(--is-accent-primary)]" aria-hidden="true" />
            <p class="m-0 text-sm font-semibold">
              {{ store.stageMessage || 'AI 面试官正在分析你的岗位 JD 与项目经历，即将发出第一道考题…' }}
            </p>
            <p class="m-0 mt-1.5 text-xs text-[var(--is-text-muted)]">
              请保持页面开启；即使网络短暂波动，10 分钟内也可无缝恢复当前进度。
            </p>
          </div>
        </GlassCard>

        <!-- 候选人作答区 + E5 语音输入 + 防误触滑动终止 -->
        <GlassCard
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          except="[data-glass-host]"
          class="space-y-4 rounded-3xl p-5 sm:p-7"
        >
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="flex items-center gap-2">
              <MessageSquareText :size="16" class="text-[var(--is-accent-teal)]" aria-hidden="true" />
              <strong class="text-sm font-bold">候选人作答台</strong>
              <span class="hidden text-xs text-[var(--is-text-muted)] sm:inline">
                支持 Markdown 与代码块 · 按 Ctrl / ⌘ + Enter 快捷发送
              </span>
            </div>

            <!-- E5 浏览器原生语音转文字 -->
            <div class="flex items-center gap-2">
              <button
                v-if="speech.isSupported.value"
                type="button"
                class="is-nav-pill"
                :class="{
                  'border-rose-500/45 bg-rose-500/15 text-rose-700 dark:text-rose-300':
                    speech.isListening.value,
                }"
                :disabled="!store.waitingForAnswer || store.answerPending"
                data-testid="speech-toggle-btn"
                @click="speech.toggle"
              >
                <MicOff v-if="speech.isListening.value" :size="13" aria-hidden="true" />
                <Mic v-else :size="13" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
                <span>{{ speech.isListening.value ? '停止语音识别' : '语音转文字' }}</span>
              </button>
              <span
                v-else
                class="text-[11px] text-[var(--is-text-muted)]"
                title="当前浏览器环境未提供 Web Speech API"
              >
                当前浏览器不支持原生语音输入
              </span>
            </div>
          </div>

          <div
            v-if="speech.isListening.value || speech.interimText.value"
            class="rounded-xl border border-[var(--is-accent-primary)]/30 bg-[color-mix(in_srgb,var(--is-accent-primary)_10%,transparent)] px-3.5 py-2 text-xs"
          >
            <span class="font-semibold text-[var(--is-accent-primary)]">正在听写：</span>
            <span>{{ speech.interimText.value || '请直接口述你的作答思路…' }}</span>
          </div>

          <p v-if="speech.speechError.value" class="m-0 text-xs text-rose-600 dark:text-rose-300">
            {{ speech.speechError.value }}
          </p>

          <textarea
            v-model="answerDraft"
            rows="6"
            :disabled="!store.waitingForAnswer || store.answerPending || !store.connected"
            :placeholder="
              store.answerPending
                ? '回答已提交，正在等待 AI 面试官评分与下一轮提问…'
                : store.waitingForAnswer
                  ? '结合核心原理、项目落地细节与边界权衡组织你的回答…'
                  : '请等待面试官完成出题后作答…'
            "
            class="is-paper-reading w-full resize-y p-4 text-sm leading-relaxed text-[var(--is-text-primary)] outline-none focus:border-[var(--is-accent-primary)] disabled:opacity-60"
            data-testid="interview-answer-input"
            @keydown="handleComposerKeydown"
          />

          <div class="flex flex-wrap items-center justify-between gap-3">
            <div class="flex items-center gap-3">
              <button
                type="button"
                class="inline-flex cursor-pointer items-center gap-1.5 border-0 bg-transparent p-0 text-xs font-medium text-[var(--is-text-muted)] hover:text-rose-600 dark:hover:text-rose-400"
                data-testid="toggle-quit-zone-btn"
                @click="showQuitZone = !showQuitZone"
              >
                <Power :size="13" aria-hidden="true" />
                <span>{{ showQuitZone ? '收起提前终止滑轨' : '需要提前结束面试？' }}</span>
              </button>
              <span class="text-xs text-[var(--is-text-muted)] tabular-nums">
                {{ answerDraft.trim().length }} 字
              </span>
            </div>

            <GlassButton
              type="button"
              material="tinted"
              size="md"
              :disabled="!canSubmitAnswer"
              class="bg-[var(--is-accent-primary)] px-6 text-white"
              data-testid="submit-answer-btn"
              @click="handleSubmitAnswer"
            >
              {{ store.answerPending ? '评分核验中…' : '提交本题回答' }}
              <template #icon><Send :size="15" aria-hidden="true" /></template>
            </GlassButton>
          </div>

          <!-- 防误触滑动提前终止区 -->
          <div
            v-if="showQuitZone"
            class="space-y-2.5 rounded-2xl border border-rose-500/30 bg-rose-500/8 p-4"
            data-testid="quit-confirm-zone"
          >
            <p class="m-0 text-xs leading-relaxed text-[var(--is-text-secondary)]">
              提前终止后不可继续作答；若已完成至少 1 道题的有效评分，系统仍会基于已作答内容生成阶段性评估报告（状态标记为
              <code class="font-mono">TERMINATED</code>）。
            </p>
            <GlassSlideToConfirm
              label="右滑到底确认提前结束本场面试"
              pending-label="正在发送终止指令并归档…"
              success-label="已确认终止面试"
              error-label="发送失败，请检查连接后重试"
              size="md"
              :reset-after="0"
              fill-class-name="bg-rose-600 text-white"
              :disabled="!store.connected"
              :on-confirm="handleSlideQuit"
            />
          </div>
        </GlassCard>
      </template>

      <!-- ==================== 已结束模式：合一一体的结算面板（不再渲染空白面试官卡或重复报错条） ==================== -->
      <GlassCard
        v-else
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-6 rounded-3xl p-6 sm:p-8"
        data-testid="interview-complete-card"
      >
        <div class="flex flex-col justify-between gap-5 lg:flex-row lg:items-center">
          <div class="flex items-start gap-4">
            <div
              class="grid size-16 shrink-0 place-items-center rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)]"
              aria-hidden="true"
            >
              <GlassThinkingOrbs
                :state="store.orbProfile.state"
                :color="store.orbProfile.color"
                :size="46"
                :paused="appearance.reducedMotion"
              />
            </div>

            <div class="space-y-2">
              <div class="flex flex-wrap items-center gap-2">
                <span
                  class="inline-flex items-center rounded-full border px-3 py-1 text-xs font-bold"
                  :class="outcomeBadgeClass(finishHeadline.tone)"
                >
                  {{ finishHeadline.badge }}
                </span>
                <span
                  v-if="store.latestScore"
                  class="rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-2.5 py-0.5 text-xs font-semibold text-[var(--is-text-secondary)]"
                  data-testid="latest-score-pill"
                >
                  末题评分：{{
                    store.latestScore.scoreStatus === 'SCORED' && store.latestScore.score !== null
                      ? `${store.latestScore.score} 分`
                      : '未计分'
                  }}
                </span>
              </div>

              <h2 class="m-0 font-display text-xl font-extrabold sm:text-2xl">
                {{ finishHeadline.title }}
              </h2>
              <p class="m-0 max-w-2xl text-sm leading-relaxed text-[var(--is-text-secondary)]">
                {{ finishHeadline.desc }}
              </p>
            </div>
          </div>

          <div class="flex shrink-0 items-center gap-5 self-start rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-5 py-3.5 text-center lg:self-center">
            <div>
              <div class="text-[11px] text-[var(--is-text-muted)]">作答轮次</div>
              <div class="font-display text-xl font-extrabold tabular-nums">
                {{ store.turns.filter((t) => Boolean(t.answer)).length }}
              </div>
            </div>
            <div class="h-8 w-px bg-[var(--is-border-subtle)]" />
            <div>
              <div class="text-[11px] text-[var(--is-text-muted)]">有效评分</div>
              <div class="font-display text-xl font-extrabold tabular-nums">
                {{ scoredCount }}
              </div>
            </div>
            <div class="h-8 w-px bg-[var(--is-border-subtle)]" />
            <div>
              <div class="text-[11px] text-[var(--is-text-muted)]">本场均分</div>
              <div class="font-display text-xl font-extrabold text-[var(--is-accent-primary)] tabular-nums">
                {{ store.averageScore ?? '—' }}
              </div>
            </div>
          </div>
        </div>

        <!-- 若 WS 已实时推送报告摘要，提供快速预览 -->
        <div
          v-if="store.report"
          class="is-paper-reading max-h-64 overflow-y-auto p-4 text-xs sm:p-5"
          data-testid="ws-inline-report-preview"
        >
          <div class="mb-2 font-bold text-[var(--is-accent-primary)]">实时评估摘要预览</div>
          <MarkdownViewer :content="store.report" />
        </div>

        <div class="flex flex-wrap items-center gap-3 border-t border-[var(--is-border-subtle)] pt-5">
          <GlassButton
            v-if="hasReportAvailable"
            type="button"
            material="tinted"
            size="md"
            class="bg-[var(--is-accent-primary)] text-white"
            data-testid="go-report-btn"
            @click="router.push(`/interviews/${interviewId}/report`)"
          >
            查看深度评估报告与雷达图
            <template #icon><FileBarChart2 :size="16" aria-hidden="true" /></template>
          </GlassButton>

          <GlassButton
            v-else
            type="button"
            material="tinted"
            size="md"
            class="bg-[var(--is-accent-primary)] text-white"
            @click="router.push('/interviews/new')"
          >
            重新发起模拟面试
            <template #icon><RotateCcw :size="15" aria-hidden="true" /></template>
          </GlassButton>

          <button
            v-if="store.scores.length > 0 || store.turns.length > 0"
            type="button"
            class="is-nav-pill"
            @click="openDrawer('scores')"
          >
            查看本场问答与评分 ({{ store.scores.length }})
          </button>

          <button
            v-if="hasReportAvailable"
            type="button"
            class="is-nav-pill"
            @click="router.push('/interviews/new')"
          >
            再来一场模拟面试
          </button>

          <button
            type="button"
            class="is-nav-pill"
            @click="router.push('/interviews')"
          >
            返回面试历史档案
          </button>
        </div>
      </GlassCard>
    </template>

    <!-- 右侧 / 底部液态玻璃抽屉：实时评分明细与问答回溯 -->
    <GlassSheet
      v-model="sheetOpen"
      v-model:snap="sheetSnap"
      title="实时评分明细与问答回溯"
      description="所有分数均由后端模型按回答要点真实核验，评分异常时绝不填充默认 50 分。"
      :snap-points="[0.5, 0.85]"
      close-label="关闭评分抽屉"
      handle-label="拖动调整抽屉高度"
      :tint="appearance.dialogTint"
      :blur="appearance.dialogBlur"
      :optics="appearance.dialogOptics"
    >
      <div class="space-y-4 pb-6">
        <GlassTabs
          v-model="sheetTab"
          :options="[
            { value: 'scores', label: `实时评分 (${store.scores.length})` },
            { value: 'timeline', label: `问答回溯 (${store.turns.length})` },
          ]"
          label="切换评分或问答记录"
          size="sm"
        />

        <!-- Tab 1: 实时评分明细 -->
        <div v-if="sheetTab === 'scores'" class="space-y-3">
          <div
            v-if="!store.scores.length"
            class="rounded-2xl border border-dashed border-[var(--is-border-subtle)] px-4 py-8 text-center text-xs text-[var(--is-text-muted)]"
          >
            提交第一道题目的回答后，这里会实时展示得分、点评、命中要点与待补强盲区。
          </div>

          <div
            v-for="item in store.scores"
            :key="item.id"
            class="space-y-2.5 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4 text-xs"
            data-testid="score-drawer-item"
          >
            <div class="flex items-center justify-between gap-2">
              <div class="flex items-center gap-2 font-bold">
                <span>第 {{ item.questionNum }} 题</span>
                <span
                  v-if="item.isFollowUp"
                  class="rounded-full bg-amber-500/15 px-2 py-0.5 text-[10px] text-amber-700 dark:text-amber-300"
                >
                  追问
                </span>
              </div>
              <span
                class="rounded-full px-2.5 py-0.5 font-mono text-xs font-extrabold"
                :class="scoreToneClass(item.score, item.scoreStatus)"
              >
                {{
                  item.scoreStatus === 'SCORED' && item.score !== null
                    ? `${item.score} 分`
                    : '评分失败（未计虚构分）'
                }}
              </span>
            </div>

            <p v-if="item.questionText" class="m-0 line-clamp-2 text-[11px] text-[var(--is-text-muted)]">
              题目：{{ item.questionText }}
            </p>

            <p v-if="item.feedback" class="m-0 leading-relaxed text-[var(--is-text-primary)]">
              {{ item.feedback }}
            </p>

            <div v-if="item.hit.length" class="flex flex-wrap items-center gap-1.5">
              <span class="font-semibold text-emerald-700 dark:text-emerald-300">命中要点：</span>
              <span
                v-for="pt in item.hit"
                :key="pt"
                class="rounded-full bg-emerald-500/14 px-2 py-0.5 text-[11px] text-emerald-800 dark:text-emerald-200"
              >
                ✓ {{ pt }}
              </span>
            </div>

            <div v-if="item.missed.length" class="flex flex-wrap items-center gap-1.5">
              <span class="font-semibold text-amber-700 dark:text-amber-300">待补强：</span>
              <span
                v-for="pt in item.missed"
                :key="pt"
                class="rounded-full bg-amber-500/14 px-2 py-0.5 text-[11px] text-amber-800 dark:text-amber-200"
              >
                ! {{ pt }}
              </span>
            </div>
          </div>
        </div>

        <!-- Tab 2: 问答回溯时间线 -->
        <div v-else class="space-y-3">
          <div
            v-if="!store.turns.length"
            class="rounded-2xl border border-dashed border-[var(--is-border-subtle)] px-4 py-8 text-center text-xs text-[var(--is-text-muted)]"
          >
            面试官发出题目后将在此处按序沉淀完整问答快照。
          </div>

          <div
            v-for="turn in store.turns"
            :key="turn.id"
            class="space-y-2.5 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4 text-xs"
          >
            <div class="flex items-center justify-between gap-2">
              <span class="font-bold text-[var(--is-accent-primary)]">
                Q{{ turn.questionNum }}{{ turn.isFollowUp ? ' · 追问' : '' }}
              </span>
              <span
                v-if="turn.scoreStatus === 'SCORED' && turn.score !== null && turn.score !== undefined"
                class="rounded-full px-2 py-0.5 font-mono font-bold"
                :class="scoreToneClass(turn.score, turn.scoreStatus)"
              >
                {{ turn.score }} 分
              </span>
            </div>
            <div class="font-medium leading-relaxed text-[var(--is-text-primary)]">
              {{ turn.question }}
            </div>
            <div
              v-if="turn.answer"
              class="rounded-xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] p-3 leading-relaxed text-[var(--is-text-secondary)] whitespace-pre-wrap"
            >
              {{ turn.answer }}
            </div>
            <div v-else class="italic text-[var(--is-text-muted)]">等待作答中…</div>
          </div>
        </div>
      </div>
    </GlassSheet>
  </section>
</template>
