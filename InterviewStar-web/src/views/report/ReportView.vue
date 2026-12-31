<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  GlassAccordion,
  GlassButton,
  GlassCard,
  GlassCheckbox,
  toast,
} from '@thegw/liquidglass-vue'
import {
  AlertTriangle,
  ArrowLeft,
  Award,
  BookOpenCheck,
  CheckCircle2,
  Compass,
  Download,
  ExternalLink,
  Mic,
  Sparkles,
  Target,
  Trash2,
  TrendingUp,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import AppDialog from '@/components/common/AppDialog.vue'
import {
  exportInterviewMarkdown,
  getInterview,
  getInterviewQuestions,
} from '@/api/interviews'
import {
  deleteInterview,
  getInterviewReport,
  updateReportReviewProgress,
} from '@/api/reports'
import type {
  InterviewQuestionSnapshot,
  InterviewReport,
  InterviewSession,
} from '@/api/types'
import RadarChartSvg from '@/components/charts/RadarChartSvg.vue'
import EmptyStateCard from '@/components/common/EmptyStateCard.vue'
import MarkdownViewer from '@/components/common/MarkdownViewer.vue'
import { useAppearanceStore } from '@/stores/appearance'

interface MergedReviewTurn {
  slotKey: string
  questionNo: number
  title: string
  question: string
  answer: string
  score: number | null
  scoreStatus: string
  comment: string
  hit: string[]
  missed: string[]
  followUpQuestion?: string
  followUpAnswer?: string
  followUpScore?: number
}

const route = useRoute()
const router = useRouter()
const appearance = useAppearanceStore()

const interviewId = computed(() => Number(route.params.id))

const loading = ref(true)
const notFound = ref(false)
const reportData = ref<InterviewReport | null>(null)
const sessionData = ref<InterviewSession | null>(null)
const questionSnapshots = ref<InterviewQuestionSnapshot[]>([])

const openReviewPanels = ref<string[]>([])
const checkedPlanTopics = ref<Record<string, boolean>>({})
const savingPlanProgress = ref(false)

const exporting = ref(false)
const deleteDialogOpen = ref(false)
const deleting = ref(false)

function checklistStorageKey(id: number): string {
  return `is_report_plan_check_v1_${id}`
}

function applyCompletedTopics(topics: string[]) {
  const next: Record<string, boolean> = {}
  for (const key of topics) {
    if (typeof key === 'string' && key.trim()) {
      next[key.trim()] = true
    }
  }
  checkedPlanTopics.value = next
}

function readLegacyLocalTopics(id: number): string[] {
  try {
    const raw = localStorage.getItem(checklistStorageKey(id))
    if (!raw) return []
    const parsed = JSON.parse(raw) as Record<string, boolean>
    return Object.entries(parsed)
      .filter(([, checked]) => Boolean(checked))
      .map(([key]) => key)
  } catch {
    return []
  }
}

async function togglePlanTopic(topicKey: string, checked: boolean) {
  const previous = { ...checkedPlanTopics.value }
  checkedPlanTopics.value = {
    ...previous,
    [topicKey]: checked,
  }
  const nextTopics = Object.entries(checkedPlanTopics.value)
    .filter(([, val]) => Boolean(val))
    .map(([key]) => key)

  savingPlanProgress.value = true
  try {
    const saved = await updateReportReviewProgress(interviewId.value, nextTopics)
    if (Array.isArray(saved)) {
      applyCompletedTopics(saved)
    }
  } catch (err) {
    checkedPlanTopics.value = previous
    toast({
      title: '同步复习进度失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    savingPlanProgress.value = false
  }
}

const levelBadgeMeta = computed(() => {
  const lvl = (reportData.value?.overallLevel || '').toUpperCase()
  if (lvl === 'A') {
    return {
      label: 'A 级 · 强烈推荐',
      cls: 'border-emerald-500/35 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300',
    }
  }
  if (lvl === 'B') {
    return {
      label: 'B 级 · 表现良好',
      cls: 'border-sky-500/35 bg-sky-500/15 text-sky-700 dark:text-sky-300',
    }
  }
  if (lvl === 'C') {
    return {
      label: 'C 级 · 有待强化',
      cls: 'border-amber-500/35 bg-amber-500/15 text-amber-700 dark:text-amber-300',
    }
  }
  if (lvl === 'D') {
    return {
      label: 'D 级 · 急需夯实',
      cls: 'border-rose-500/35 bg-rose-500/15 text-rose-700 dark:text-rose-300',
    }
  }
  return {
    label: lvl ? `${lvl} 级评估` : '综合评估已归档',
    cls: 'border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] text-[var(--is-text-secondary)]',
  }
})

const dimensionEntries = computed(() => {
  const raw = reportData.value?.dimensionScore
  if (!raw || typeof raw !== 'object') return []
  return Object.entries(raw).map(([key, val]) => ({
    key,
    score: Math.round((Number(val) || 0) * 10) / 10,
  }))
})

const mergedReviews = computed<MergedReviewTurn[]>(() => {
  const detailed = reportData.value?.report?.detailed_review ?? []
  const snaps = questionSnapshots.value

  if (snaps.length > 0) {
    return snaps.map((snap, idx) => {
      const matchedDetail = detailed[idx]
      const rawScore =
        typeof snap.score === 'number'
          ? snap.score
          : typeof matchedDetail?.score === 'number'
            ? matchedDetail.score
            : null
      const status = snap.scoreStatus || (rawScore !== null ? 'SCORED' : 'PENDING')
      const scoreLabel =
        status === 'SCORED' && rawScore !== null
          ? `${rawScore} 分`
          : status === 'FAILED'
            ? '评分异常（未计虚构分）'
            : '未作答'
      const preview = snap.questionSnapshot.replace(/\s+/g, ' ').slice(0, 42)

      return {
        slotKey: `q_${idx + 1}`,
        questionNo: snap.questionNo || idx + 1,
        title: `第 ${snap.questionNo || idx + 1} 题 · ${scoreLabel} — ${preview}${snap.questionSnapshot.length > 42 ? '…' : ''}`,
        question: snap.questionSnapshot,
        answer: snap.userAnswer ?? snap.answer ?? matchedDetail?.user_answer ?? '',
        score: status === 'SCORED' ? rawScore : null,
        scoreStatus: status,
        comment: snap.feedback || matchedDetail?.comment || '',
        hit: snap.keyPointsHit ?? matchedDetail?.key_points_hit ?? [],
        missed: snap.keyPointsMissed ?? matchedDetail?.key_points_missed ?? [],
        followUpQuestion: snap.followUpQuestion,
        followUpAnswer: snap.followUpAnswer,
        followUpScore: snap.followUpScore,
      }
    })
  }

  return detailed.map((item, idx) => {
    const qText = item.question_content || `面试考察题 #${idx + 1}`
    const rawScore = typeof item.score === 'number' ? item.score : null
    const scoreLabel = rawScore !== null ? `${rawScore} 分` : '未计分'
    const preview = qText.replace(/\s+/g, ' ').slice(0, 42)

    return {
      slotKey: `q_${idx + 1}`,
      questionNo: idx + 1,
      title: `第 ${idx + 1} 题 · ${scoreLabel} — ${preview}${qText.length > 42 ? '…' : ''}`,
      question: qText,
      answer: item.user_answer ?? '',
      score: rawScore,
      scoreStatus: rawScore !== null ? 'SCORED' : 'PENDING',
      comment: item.comment || '',
      hit: item.key_points_hit ?? [],
      missed: item.key_points_missed ?? [],
    }
  })
})

const accordionItems = computed(() =>
  mergedReviews.value.map((item) => ({
    value: item.slotKey,
    title: item.title,
    content: item.comment || '展开查看完整题干、作答内容与要点分析',
  })),
)

const studyPlanList = computed(() => reportData.value?.reviewPlan?.study_plan ?? [])
const weakAreasList = computed(() => reportData.value?.reviewPlan?.weak_areas ?? [])
const resourcesList = computed(() => reportData.value?.reviewPlan?.resources ?? [])

const completedPlanCount = computed(() => {
  return studyPlanList.value.filter((_, idx) => Boolean(checkedPlanTopics.value[`plan-${idx}`]))
    .length
})

const planCompletionPercent = computed(() => {
  if (!studyPlanList.value.length) return 0
  return Math.round((completedPlanCount.value / studyPlanList.value.length) * 100)
})

function isSafeHttpUrl(url?: string): boolean {
  return Boolean(url && /^https?:\/\//i.test(url.trim()))
}

function formatDateTime(iso?: string): string {
  if (!iso) return '—'
  const normalized = iso.replace('T', ' ')
  return normalized.length > 16 ? normalized.slice(0, 16) : normalized
}

async function loadReportBundle(id: number) {
  if (!Number.isFinite(id) || id <= 0) {
    notFound.value = true
    loading.value = false
    return
  }

  loading.value = true
  notFound.value = false
  checkedPlanTopics.value = {}

  try {
    const [repRes, sesRes, qRes] = await Promise.allSettled([
      getInterviewReport(id),
      getInterview(id),
      getInterviewQuestions(id),
    ])

    if (sesRes.status === 'fulfilled') {
      sessionData.value = sesRes.value
    }
    if (qRes.status === 'fulfilled') {
      questionSnapshots.value = qRes.value ?? []
    }

    if (repRes.status === 'fulfilled') {
      reportData.value = repRes.value
      const serverTopics = Array.isArray(repRes.value.completedTopics)
        ? repRes.value.completedTopics
        : []
      if (serverTopics.length > 0) {
        applyCompletedTopics(serverTopics)
        try {
          localStorage.removeItem(checklistStorageKey(id))
        } catch {
          // 忽略存储清理异常
        }
      } else {
        const legacyTopics = readLegacyLocalTopics(id)
        if (legacyTopics.length > 0) {
          applyCompletedTopics(legacyTopics)
          void updateReportReviewProgress(id, legacyTopics)
            .then((saved) => {
              if (Array.isArray(saved)) {
                applyCompletedTopics(saved)
              }
              try {
                localStorage.removeItem(checklistStorageKey(id))
              } catch {
                // 忽略存储清理异常
              }
            })
            .catch(() => {
              // 静默迁移失败时不阻塞报告阅读
            })
        }
      }
      const firstKey = mergedReviews.value[0]?.slotKey
      if (firstKey) {
        openReviewPanels.value = [firstKey]
      }
    } else {
      notFound.value = true
    }
  } finally {
    loading.value = false
  }
}

async function handleExportMarkdown() {
  if (exporting.value) return
  exporting.value = true
  try {
    const blob = await exportInterviewMarkdown(interviewId.value)
    const objectUrl = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = objectUrl
    anchor.download = `interview-report-${interviewId.value}.md`
    document.body.appendChild(anchor)
    anchor.click()
    anchor.remove()
    URL.revokeObjectURL(objectUrl)
    toast({
      title: 'Markdown 评估档案已导出',
      description: `已下载 interview-report-${interviewId.value}.md`,
      type: 'success',
    })
  } catch (err) {
    toast({
      title: '导出失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    exporting.value = false
  }
}

async function handleConfirmDelete() {
  if (deleting.value) return
  deleting.value = true
  try {
    await deleteInterview(interviewId.value)
    deleteDialogOpen.value = false
    toast({
      title: '本场面试与报告已彻底删除',
      description: '原始 JD / 简历、问答快照与评估报告均已安全销毁。',
      type: 'success',
    })
    await router.push('/interviews')
  } catch (err) {
    toast({
      title: '删除失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    deleting.value = false
  }
}

watch(interviewId, (nextId) => {
  void loadReportBundle(nextId)
})

onMounted(() => {
  void loadReportBundle(interviewId.value)
})
</script>

<template>
  <section class="mx-auto max-w-6xl space-y-6 pb-10">
    <!-- 顶部导航与导出/删除工具栏 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="flex items-center gap-2">
        <button
          type="button"
          class="is-nav-pill"
          @click="router.push('/interviews')"
        >
          <ArrowLeft :size="14" aria-hidden="true" />
          <span>返回面试档案</span>
        </button>

        <span class="rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-3 py-1 text-xs font-bold tabular-nums">
          报告 #{{ interviewId }}
        </span>
      </div>

      <div v-if="reportData && !notFound" class="flex flex-wrap items-center gap-2">
        <button
          type="button"
          class="is-nav-pill"
          :disabled="exporting"
          data-testid="report-export-md-btn"
          @click="handleExportMarkdown"
        >
          <Download :size="14" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <span>{{ exporting ? '正在导出…' : '导出 Markdown 档案' }}</span>
        </button>

        <button
          type="button"
          class="is-nav-pill text-rose-600 dark:text-rose-400"
          data-testid="report-delete-btn"
          @click="deleteDialogOpen = true"
        >
          <Trash2 :size="14" aria-hidden="true" />
          <span>删除本场记录</span>
        </button>
      </div>
    </div>

    <!-- 加载中 -->
    <GlassCard
      v-if="loading"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="rounded-3xl p-10 text-center text-sm text-[var(--is-text-secondary)]"
    >
      正在加载多维能力评估报告与逐题复盘快照…
    </GlassCard>

    <!-- 404 或未生成评估报告（例如未产生有效作答即终止，绝不伪造报告） -->
    <div v-else-if="notFound || !reportData" class="py-8" data-testid="report-not-found">
      <EmptyStateCard
        title="未找到该场面试的评估报告"
        description="该场面试可能尚未完成评估、在未产生有效评分前即终止（系统不生成虚构评估报告），或属于无权访问的记录。"
        action-label="返回面试历史档案"
        @action="router.push('/interviews')"
      />
    </div>

    <template v-else>
      <!-- 第一层 Bento：综合定级得分英雄卡 + SVG 多维能力雷达图 -->
      <div class="grid gap-6 lg:grid-cols-[1.18fr_0.82fr]">
        <GlassCard
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          except="[data-glass-host]"
          class="flex flex-col justify-between gap-6 rounded-3xl p-6 sm:p-8"
          data-testid="report-hero-card"
        >
          <div class="space-y-4">
            <div class="flex flex-wrap items-center gap-2">
              <span
                class="inline-flex items-center rounded-full border px-3 py-1 text-xs font-bold"
                :class="levelBadgeMeta.cls"
                data-testid="report-overall-level"
              >
                {{ levelBadgeMeta.label }}
              </span>
              <span
                v-if="sessionData?.status === 'TERMINATED'"
                class="rounded-full border border-amber-500/35 bg-amber-500/14 px-2.5 py-0.5 text-xs font-semibold text-amber-700 dark:text-amber-300"
              >
                提前终止 · 基于已作答部分评定
              </span>
              <span class="text-xs text-[var(--is-text-muted)]">
                生成于 {{ formatDateTime(reportData.createdAt) }}
              </span>
            </div>

            <div class="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
              <div class="space-y-1">
                <div class="text-xs font-semibold text-[var(--is-text-muted)]">考察目标岗位</div>
                <h1 class="m-0 font-display text-2xl font-extrabold tracking-tight sm:text-3xl">
                  {{ sessionData?.position || 'AI 技术模拟面试综合报告' }}
                </h1>
              </div>

              <div class="flex items-baseline gap-1.5 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-5 py-3">
                <span
                  class="font-display text-4xl font-extrabold text-[var(--is-accent-primary)] tabular-nums"
                  data-testid="report-overall-score"
                >
                  {{ reportData.overallScore }}
                </span>
                <span class="text-xs font-semibold text-[var(--is-text-muted)]">/ 100 分</span>
              </div>
            </div>

            <div
              v-if="reportData.report?.summary"
              class="is-paper-reading p-4 text-sm leading-relaxed text-[var(--is-text-primary)]"
            >
              <div class="mb-1.5 flex items-center gap-1.5 text-xs font-bold text-[var(--is-accent-primary)]">
                <Sparkles :size="13" aria-hidden="true" />
                <span>面试官综合评语</span>
              </div>
              <p class="m-0">{{ reportData.report.summary }}</p>
            </div>
          </div>

          <div class="flex flex-wrap items-center justify-between gap-3 border-t border-[var(--is-border-subtle)] pt-4">
            <span class="text-xs text-[var(--is-text-muted)]">
              共复盘 {{ mergedReviews.length }} 道面试快照 · 薄弱点已自动汇入个人成长中心
            </span>
            <GlassButton
              type="button"
              material="tinted"
              size="sm"
              class="bg-[var(--is-accent-primary)] text-white"
              @click="router.push('/interviews/new')"
            >
              针对短板再练一场
              <template #icon><Mic :size="14" aria-hidden="true" /></template>
            </GlassButton>
          </div>
        </GlassCard>

        <!-- 右侧：SVG 多维能力雷达图 -->
        <GlassCard
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          except="[data-glass-host]"
          class="flex flex-col justify-between gap-4 rounded-3xl p-6"
        >
          <div class="flex items-center justify-between">
            <div class="flex items-center gap-2">
              <Compass :size="17" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
              <h2 class="m-0 font-display text-base font-bold">能力维度模型</h2>
            </div>
            <span class="text-xs text-[var(--is-text-muted)]">0 – 100 量化映射</span>
          </div>

          <RadarChartSvg :dimensions="reportData.dimensionScore ?? null" :size="290" />

          <div v-if="dimensionEntries.length" class="flex flex-wrap gap-2">
            <span
              v-for="dim in dimensionEntries"
              :key="dim.key"
              class="inline-flex items-center gap-1.5 rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-2.5 py-1 text-xs"
            >
              <span class="font-medium text-[var(--is-text-secondary)]">{{ dim.key }}</span>
              <strong class="font-mono text-[var(--is-accent-primary)]">{{ dim.score }}</strong>
            </span>
          </div>
        </GlassCard>
      </div>

      <!-- 第二层：核心优势 vs 待突破短板双栏 -->
      <div class="grid gap-6 md:grid-cols-2">
        <GlassCard
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          except="[data-glass-host]"
          class="space-y-3.5 rounded-3xl p-6"
        >
          <div class="flex items-center gap-2">
            <Award :size="18" class="text-emerald-500" aria-hidden="true" />
            <h2 class="m-0 font-display text-base font-bold">表现亮点与优势</h2>
          </div>

          <ul
            v-if="reportData.strengths?.length"
            class="m-0 list-none space-y-2.5 p-0 text-xs leading-relaxed sm:text-sm"
          >
            <li
              v-for="(item, idx) in reportData.strengths"
              :key="`str-${idx}`"
              class="flex items-start gap-2.5 rounded-2xl border border-emerald-500/25 bg-emerald-500/8 px-3.5 py-2.5"
            >
              <CheckCircle2 :size="15" class="mt-0.5 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
              <span>{{ item }}</span>
            </li>
          </ul>
          <p v-else class="m-0 text-xs text-[var(--is-text-muted)]">本场暂无单独列出的亮点摘要。</p>
        </GlassCard>

        <GlassCard
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          except="[data-glass-host]"
          class="space-y-3.5 rounded-3xl p-6"
        >
          <div class="flex items-center justify-between gap-2">
            <div class="flex items-center gap-2">
              <AlertTriangle :size="18" class="text-amber-500" aria-hidden="true" />
              <h2 class="m-0 font-display text-base font-bold">待补强知识盲区</h2>
            </div>
            <span v-if="weakAreasList.length" class="text-xs text-[var(--is-text-muted)]">
              已关联 {{ weakAreasList.length }} 个重点方向
            </span>
          </div>

          <ul
            v-if="reportData.weaknesses?.length"
            class="m-0 list-none space-y-2.5 p-0 text-xs leading-relaxed sm:text-sm"
          >
            <li
              v-for="(item, idx) in reportData.weaknesses"
              :key="`weak-${idx}`"
              class="flex items-start gap-2.5 rounded-2xl border border-amber-500/25 bg-amber-500/8 px-3.5 py-2.5"
            >
              <TrendingUp :size="15" class="mt-0.5 shrink-0 text-amber-600 dark:text-amber-400" aria-hidden="true" />
              <span>{{ item }}</span>
            </li>
          </ul>
          <p v-else class="m-0 text-xs text-[var(--is-text-muted)]">本场未检出明显短板项。</p>

          <div v-if="weakAreasList.length" class="flex flex-wrap gap-2 pt-1">
            <span
              v-for="area in weakAreasList"
              :key="area.topic"
              class="inline-flex items-center gap-1.5 rounded-full border border-rose-500/30 bg-rose-500/10 px-2.5 py-1 text-xs font-semibold text-rose-700 dark:text-rose-300"
            >
              <span>{{ area.topic }}</span>
              <span class="font-mono">{{ area.score }}分</span>
              <span v-if="area.priority" class="opacity-75">· {{ area.priority }}</span>
            </span>
          </div>
        </GlassCard>
      </div>

      <!-- 第三层：逐题深度复盘手风琴（GlassAccordion） -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-4 rounded-3xl p-6 sm:p-7"
        data-testid="report-questions-review"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <BookOpenCheck :size="18" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
            <h2 class="m-0 font-display text-lg font-bold">逐题问答快照与深度点评</h2>
          </div>
          <span class="text-xs text-[var(--is-text-muted)]">
            基于面试当次冻结快照渲染，不受后续题库修改影响
          </span>
        </div>

        <GlassAccordion
          v-if="accordionItems.length"
          v-model="openReviewPanels"
          :items="accordionItems"
          multiple
          variant="tiles"
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
        >
          <template v-for="turn in mergedReviews" :key="turn.slotKey" #[turn.slotKey]>
            <div class="mt-2 space-y-3 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4 text-xs sm:p-5">
              <div>
                <div class="mb-1.5 font-bold text-[var(--is-accent-primary)]">考察原题</div>
                <MarkdownViewer :content="turn.question" />
              </div>

              <div class="rounded-xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] p-3.5">
                <div class="mb-1 font-bold text-[var(--is-text-primary)]">你的回答</div>
                <p class="m-0 whitespace-pre-wrap leading-relaxed text-[var(--is-text-secondary)]">
                  {{ turn.answer || '（本题未提交有效作答）' }}
                </p>
              </div>

              <div v-if="turn.comment" class="space-y-1">
                <div class="font-bold text-[var(--is-text-primary)]">面试官点评</div>
                <p class="m-0 leading-relaxed text-[var(--is-text-secondary)]">{{ turn.comment }}</p>
              </div>

              <div v-if="turn.hit.length" class="flex flex-wrap items-center gap-1.5">
                <span class="font-bold text-emerald-700 dark:text-emerald-300">命中要点：</span>
                <span
                  v-for="pt in turn.hit"
                  :key="pt"
                  class="rounded-full bg-emerald-500/14 px-2.5 py-0.5 text-[11px] font-medium text-emerald-800 dark:text-emerald-200"
                >
                  ✓ {{ pt }}
                </span>
              </div>

              <div v-if="turn.missed.length" class="flex flex-wrap items-center gap-1.5">
                <span class="font-bold text-amber-700 dark:text-amber-300">遗漏盲区：</span>
                <span
                  v-for="pt in turn.missed"
                  :key="pt"
                  class="rounded-full bg-amber-500/14 px-2.5 py-0.5 text-[11px] font-medium text-amber-800 dark:text-amber-200"
                >
                  ! {{ pt }}
                </span>
              </div>

              <!-- 关联追问记录 -->
              <div
                v-if="turn.followUpQuestion"
                class="space-y-2 border-t border-dashed border-[var(--is-border-subtle)] pt-3"
              >
                <div class="flex items-center justify-between">
                  <span class="font-bold text-amber-700 dark:text-amber-300">↳ 深度追问</span>
                  <span
                    v-if="typeof turn.followUpScore === 'number'"
                    class="rounded-full bg-amber-500/15 px-2 py-0.5 font-mono font-bold text-amber-700 dark:text-amber-300"
                  >
                    追问得分 {{ turn.followUpScore }}
                  </span>
                </div>
                <div class="font-medium text-[var(--is-text-primary)]">{{ turn.followUpQuestion }}</div>
                <div class="text-[var(--is-text-secondary)]">
                  追问作答：{{ turn.followUpAnswer || '未作答' }}
                </div>
              </div>
            </div>
          </template>
        </GlassAccordion>

        <p v-else class="m-0 text-xs text-[var(--is-text-muted)]">暂无逐题复盘明细。</p>
      </GlassCard>

      <!-- 第四层：个性化靶向复习计划（支持本地完成勾选） + 推荐学习资源 -->
      <GlassCard
        v-if="studyPlanList.length || resourcesList.length"
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-5 rounded-3xl p-6 sm:p-7"
        data-testid="report-study-plan-card"
      >
        <div class="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
          <div class="flex items-center gap-2">
            <Target :size="18" class="text-[var(--is-accent-teal)]" aria-hidden="true" />
            <h2 class="m-0 font-display text-lg font-bold">靶向复习计划与推荐资料</h2>
          </div>

          <div v-if="studyPlanList.length" class="flex items-center gap-2 text-xs">
            <span
              class="rounded-full border border-[var(--is-border-subtle)] px-2 py-0.5 text-[10px] text-[var(--is-text-muted)]"
              data-testid="report-plan-sync-badge"
            >
              {{ savingPlanProgress ? '正在同步…' : '云端实时同步' }}
            </span>
            <strong class="font-mono text-[var(--is-accent-teal)]" data-testid="report-plan-progress-text">
              已完成 {{ completedPlanCount }} / {{ studyPlanList.length }} ({{ planCompletionPercent }}%)
            </strong>
          </div>
        </div>

        <div
          v-if="studyPlanList.length"
          class="h-1.5 w-full overflow-hidden rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_10%,transparent)]"
        >
          <div
            class="h-full rounded-full bg-[var(--is-accent-teal)] transition-all duration-300"
            :style="{ width: `${planCompletionPercent}%` }"
          />
        </div>

        <div v-if="studyPlanList.length" class="grid gap-4 md:grid-cols-2">
          <div
            v-for="(planItem, idx) in studyPlanList"
            :key="`plan-${idx}`"
            class="space-y-2.5 rounded-2xl border p-4 transition-colors"
            :class="
              checkedPlanTopics[`plan-${idx}`]
                ? 'border-emerald-500/35 bg-emerald-500/8'
                : 'border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)]'
            "
          >
            <div class="flex items-start justify-between gap-3">
              <GlassCheckbox
                :model-value="Boolean(checkedPlanTopics[`plan-${idx}`])"
                :label="planItem.topic"
                :description="planItem.objective"
                :theme="appearance.theme"
                size="sm"
                :data-testid="`report-plan-checkbox-${idx}`"
                @update:model-value="togglePlanTopic(`plan-${idx}`, $event)"
              />
              <span
                v-if="planItem.time_estimate"
                class="shrink-0 rounded-full bg-[color-mix(in_srgb,var(--is-accent-teal)_14%,transparent)] px-2.5 py-0.5 text-[11px] font-semibold text-[var(--is-accent-teal)]"
              >
                {{ planItem.time_estimate }}
              </span>
            </div>

            <ul
              v-if="planItem.actions?.length"
              class="m-0 list-disc space-y-1 pl-7 text-xs text-[var(--is-text-secondary)]"
            >
              <li v-for="(act, aIdx) in planItem.actions" :key="`act-${aIdx}`">{{ act }}</li>
            </ul>
          </div>
        </div>

        <div v-if="resourcesList.length" class="space-y-2.5 border-t border-[var(--is-border-subtle)] pt-4">
          <h3 class="m-0 text-sm font-bold">延伸参考学习资源</h3>
          <div class="grid gap-3 sm:grid-cols-2">
            <div
              v-for="(res, rIdx) in resourcesList"
              :key="`res-${rIdx}`"
              class="flex flex-col justify-between gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5 text-xs"
            >
              <div class="space-y-1">
                <div class="flex items-center justify-between gap-2">
                  <strong class="text-[var(--is-text-primary)]">{{ res.title }}</strong>
                  <span class="rounded-full bg-[color-mix(in_srgb,var(--is-accent-primary)_12%,transparent)] px-2 py-0.5 text-[10px] font-semibold text-[var(--is-accent-primary)]">
                    {{ res.type || '资料' }}
                  </span>
                </div>
                <p v-if="res.desc" class="m-0 leading-relaxed text-[var(--is-text-secondary)]">
                  {{ res.desc }}
                </p>
              </div>

              <a
                v-if="isSafeHttpUrl(res.url)"
                :href="res.url"
                target="_blank"
                rel="noopener noreferrer"
                class="inline-flex items-center gap-1 font-semibold text-[var(--is-accent-primary)] no-underline hover:underline"
              >
                <span>打开参考链接</span>
                <ExternalLink :size="12" aria-hidden="true" />
              </a>
            </div>
          </div>
        </div>
      </GlassCard>
    </template>

    <!-- 删除确认弹窗 -->
    <AppDialog
      v-model="deleteDialogOpen"
      alert
      title="彻底删除本场面试与报告"
      description="删除后将永久清除该场面试的原始 JD / 简历、问答记录与本份评估报告，无法恢复。"
      confirm-label="关闭"
    >
      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" @click="deleteDialogOpen = false">取消</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="deleting"
            class="bg-rose-600 text-white"
            data-testid="confirm-delete-report-btn"
            @click="handleConfirmDelete"
          >
            {{ deleting ? '删除中…' : '确认永久删除' }}
          </GlassButton>
        </div>
      </template>
    </AppDialog>
  </section>
</template>
