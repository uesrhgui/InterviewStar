<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  GlassButton,
  GlassCard,
  GlassDateReel,
  GlassDialog,
  GlassInput,
  GlassSwipeList,
  GlassTabs,
  toast,
  type GlassSwipeListAction,
  type GlassSwipeListItem,
} from '@thegw/liquidglass-vue'
import {
  CalendarRange,
  ChevronLeft,
  ChevronRight,
  Download,
  FileBarChart2,
  FolderClock,
  Mic,
  Play,
  RotateCcw,
  Search,
  Trash2,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import { exportInterviewMarkdown, listInterviewHistory } from '@/api/interviews'
import { deleteInterview } from '@/api/reports'
import type { InterviewHistoryItem } from '@/api/types'
import EmptyStateCard from '@/components/common/EmptyStateCard.vue'
import { useAppearanceStore } from '@/stores/appearance'
import { isTerminalSessionStatus } from '@/stores/interview'

interface TimelineGroup {
  key: 'today' | 'yesterday' | 'week' | 'older'
  label: string
  records: InterviewHistoryItem[]
  swipeItems: GlassSwipeListItem[]
}

const PAGE_SIZE = 12
const currentYear = new Date().getFullYear()

const router = useRouter()
const appearance = useAppearanceStore()

const loading = ref(true)
const records = ref<InterviewHistoryItem[]>([])
const total = ref(0)
const currentPage = ref(1)

const positionKeyword = ref('')
const statusFilter = ref<string | null>('ALL')
const showDatePanel = ref(false)
const startDate = ref<string | null>(null)
const endDate = ref<string | null>(null)

const exportingId = ref<number | null>(null)
const deleteTarget = ref<InterviewHistoryItem | null>(null)
const deleteDialogOpen = ref(false)
const deleting = ref(false)

const statusTabs = [
  { value: 'ALL', label: '全部状态' },
  { value: 'COMPLETED', label: '已完成' },
  { value: 'TERMINATED', label: '提前终止' },
  { value: 'INTERRUPTED', label: '已中断' },
  { value: 'FAILED', label: '异常闭合' },
] as const

const recordMap = computed(() => {
  const map = new Map<number, InterviewHistoryItem>()
  for (const item of records.value) {
    map.set(item.id, item)
  }
  return map
})

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

const summaryMetrics = computed(() => {
  const completedItems = records.value.filter((r) => r.status === 'COMPLETED')
  const scoredItems = records.value.filter(
    (r) => typeof r.overallScore === 'number' && Number.isFinite(r.overallScore),
  )
  const avg =
    scoredItems.length > 0
      ? Math.round(
          (scoredItems.reduce((acc, r) => acc + Number(r.overallScore ?? 0), 0) /
            scoredItems.length) *
            10,
        ) / 10
      : null
  return {
    completedOnPage: completedItems.length,
    avgScoreOnPage: avg,
  }
})

function statusMeta(status?: string) {
  const upper = (status || '').toUpperCase()
  if (upper === 'COMPLETED') {
    return {
      label: '已完成',
      cls: 'border-emerald-500/35 bg-emerald-500/14 text-emerald-700 dark:text-emerald-300',
    }
  }
  if (upper === 'TERMINATED') {
    return {
      label: '提前终止',
      cls: 'border-amber-500/35 bg-amber-500/14 text-amber-700 dark:text-amber-300',
    }
  }
  if (upper === 'INTERRUPTED') {
    return {
      label: '超时中断',
      cls: 'border-amber-500/35 bg-amber-500/14 text-amber-700 dark:text-amber-300',
    }
  }
  if (upper === 'FAILED') {
    return {
      label: '异常闭合',
      cls: 'border-rose-500/35 bg-rose-500/14 text-rose-700 dark:text-rose-300',
    }
  }
  return {
    label: '进行中',
    cls: 'border-sky-500/35 bg-sky-500/14 text-sky-700 dark:text-sky-300',
  }
}

function formatDateTime(iso?: string): string {
  if (!iso) return '—'
  const normalized = iso.replace('T', ' ')
  return normalized.length > 16 ? normalized.slice(0, 16) : normalized
}

function classifyBucket(iso?: string): 'today' | 'yesterday' | 'week' | 'older' {
  if (!iso) return 'older'
  const time = Date.parse(iso)
  if (!Number.isFinite(time)) return 'older'

  const now = new Date()
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
  const startOfYesterday = startOfToday - 24 * 60 * 60 * 1000
  const startOfWeekWindow = startOfToday - 6 * 24 * 60 * 60 * 1000

  if (time >= startOfToday) return 'today'
  if (time >= startOfYesterday) return 'yesterday'
  if (time >= startOfWeekWindow) return 'week'
  return 'older'
}

function toSwipeItem(item: InterviewHistoryItem): GlassSwipeListItem {
  const meta = statusMeta(item.status)
  const scorePart =
    typeof item.overallScore === 'number'
      ? `综合 ${item.overallScore} 分${item.overallLevel ? ` (${item.overallLevel})` : ''}`
      : '暂无综合评分'
  const countPart =
    typeof item.questionCount === 'number' ? `共 ${item.questionCount} 题` : '题数待统计'
  const canViewReport =
    item.status === 'COMPLETED' ||
    typeof item.overallScore === 'number' ||
    (item.status === 'TERMINATED' && (item.questionCount ?? 0) > 0)

  const actions: GlassSwipeListAction[] = []
  if (!isTerminalSessionStatus(item.status)) {
    actions.push({ id: 'resume', label: '继续面试', color: '#0d9488' })
  } else if (canViewReport) {
    actions.push({ id: 'report', label: '查看报告', color: '#1463df' })
    actions.push({ id: 'export', label: '导出MD', color: '#0b99b8' })
  } else {
    actions.push({ id: 'room', label: '查看会话', color: '#64748b' })
  }
  actions.push({ id: 'delete', label: '删除', color: '#dc2626' })

  return {
    id: item.id,
    title: `${item.position || '未命名技术岗位'} · #${item.id}`,
    description: `${meta.label} · ${scorePart} · ${countPart} · ${formatDateTime(item.createdAt)}`,
    actions,
  }
}

const timelineGroups = computed<TimelineGroup[]>(() => {
  const buckets: Record<'today' | 'yesterday' | 'week' | 'older', InterviewHistoryItem[]> = {
    today: [],
    yesterday: [],
    week: [],
    older: [],
  }
  for (const item of records.value) {
    buckets[classifyBucket(item.createdAt)].push(item)
  }

  const defs: Array<{ key: 'today' | 'yesterday' | 'week' | 'older'; label: string }> = [
    { key: 'today', label: '今天' },
    { key: 'yesterday', label: '昨天' },
    { key: 'week', label: '7 天内' },
    { key: 'older', label: '更早' },
  ]

  return defs
    .filter((d) => buckets[d.key].length > 0)
    .map((d) => ({
      key: d.key,
      label: d.label,
      records: buckets[d.key],
      swipeItems: buckets[d.key].map(toSwipeItem),
    }))
})

async function fetchHistory(page = 1) {
  loading.value = true
  currentPage.value = page
  try {
    const res = await listInterviewHistory({
      position: positionKeyword.value.trim() || undefined,
      status: statusFilter.value && statusFilter.value !== 'ALL' ? statusFilter.value : undefined,
      startDate: startDate.value || undefined,
      endDate: endDate.value || undefined,
      page,
      size: PAGE_SIZE,
    })
    records.value = res.records ?? []
    total.value = Number(res.total ?? records.value.length)
  } catch (err) {
    toast({
      title: '加载面试历史失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    loading.value = false
  }
}

function handleApplyFilters() {
  void fetchHistory(1)
}

function handleResetFilters() {
  positionKeyword.value = ''
  statusFilter.value = 'ALL'
  startDate.value = null
  endDate.value = null
  showDatePanel.value = false
  void fetchHistory(1)
}

function handleStatusTabChange(nextStatus: string | null) {
  statusFilter.value = nextStatus || 'ALL'
  void fetchHistory(1)
}

function canOpenReport(item: InterviewHistoryItem): boolean {
  return (
    item.status === 'COMPLETED' ||
    typeof item.overallScore === 'number' ||
    (item.status === 'TERMINATED' && (item.questionCount ?? 0) > 0)
  )
}

async function handleExportMarkdown(item: InterviewHistoryItem) {
  if (exportingId.value === item.id) return
  exportingId.value = item.id
  try {
    const blob = await exportInterviewMarkdown(item.id)
    const objectUrl = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = objectUrl
    anchor.download = `interview-report-${item.id}.md`
    document.body.appendChild(anchor)
    anchor.click()
    anchor.remove()
    URL.revokeObjectURL(objectUrl)
    toast({
      title: 'Markdown 复盘档案已导出',
      description: `已下载 interview-report-${item.id}.md`,
      type: 'success',
    })
  } catch (err) {
    toast({
      title: '导出失败',
      description:
        err instanceof ApiError
          ? err.message
          : '该场面试可能尚未生成可导出的评估报告',
      type: 'error',
    })
  } finally {
    exportingId.value = null
  }
}

function askDeleteInterview(item: InterviewHistoryItem) {
  deleteTarget.value = item
  deleteDialogOpen.value = true
}

async function confirmDeleteInterview() {
  const target = deleteTarget.value
  if (!target || deleting.value) return
  deleting.value = true
  try {
    await deleteInterview(target.id)
    records.value = records.value.filter((r) => r.id !== target.id)
    total.value = Math.max(0, total.value - 1)
    deleteDialogOpen.value = false
    deleteTarget.value = null
    toast({
      title: '面试档案已彻底删除',
      description: '原始 JD / 简历、问答快照与评估报告均已清理。',
      type: 'success',
    })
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

function handleSwipeAction(action: GlassSwipeListAction, swipeItem: GlassSwipeListItem) {
  const record = recordMap.value.get(Number(swipeItem.id))
  if (!record) return
  if (action.id === 'resume' || action.id === 'room') {
    void router.push(`/interviews/${record.id}`)
  } else if (action.id === 'report') {
    void router.push(`/interviews/${record.id}/report`)
  } else if (action.id === 'export') {
    void handleExportMarkdown(record)
  } else if (action.id === 'delete') {
    askDeleteInterview(record)
  }
}

onMounted(() => {
  void fetchHistory(1)
})
</script>

<template>
  <section class="mx-auto max-w-6xl space-y-6 pb-8">
    <!-- 顶部英雄头与核心统计 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-5 rounded-3xl p-6 sm:p-7"
    >
      <div class="flex flex-col justify-between gap-4 lg:flex-row lg:items-center">
        <div class="space-y-2">
          <div class="flex flex-wrap items-center gap-2">
            <span class="inline-flex items-center gap-1.5 rounded-full bg-[var(--is-accent-primary)] px-3 py-1 text-xs font-bold text-white">
              <FolderClock :size="13" aria-hidden="true" />
              <span>面试历史档案中心</span>
            </span>
            <span class="rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-2.5 py-0.5 text-xs font-medium text-[var(--is-text-secondary)]">
              支持时间轴归档 · Markdown 一键导出 · 隐私彻底销毁
            </span>
          </div>

          <h1 class="m-0 font-display text-2xl font-extrabold tracking-tight sm:text-3xl">
            复盘每一场实战演练，见证能力进阶曲线
          </h1>
        </div>

        <div class="flex flex-wrap items-center gap-3">
          <div class="flex items-center gap-4 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-4 py-2.5 text-center">
            <div>
              <div class="text-[11px] text-[var(--is-text-muted)]">累计记录</div>
              <div class="font-display text-lg font-extrabold tabular-nums" data-testid="history-total-count">
                {{ total }}
              </div>
            </div>
            <div class="h-7 w-px bg-[var(--is-border-subtle)]" />
            <div>
              <div class="text-[11px] text-[var(--is-text-muted)]">本页均分</div>
              <div class="font-display text-lg font-extrabold text-[var(--is-accent-primary)] tabular-nums">
                {{ summaryMetrics.avgScoreOnPage ?? '—' }}
              </div>
            </div>
          </div>

          <GlassButton
            type="button"
            material="tinted"
            size="md"
            class="bg-[var(--is-accent-primary)] text-white"
            @click="router.push('/interviews/new')"
          >
            发起新模拟面试
            <template #icon><Mic :size="15" aria-hidden="true" /></template>
          </GlassButton>
        </div>
      </div>

      <!-- 多维筛选栏：岗位关键词 + 状态 Tabs + GlassDateReel 日期滚轮面板 -->
      <div class="space-y-3 border-t border-[var(--is-border-subtle)] pt-4">
        <div class="flex flex-col justify-between gap-3 lg:flex-row lg:items-end">
          <div class="w-full max-w-md">
            <GlassInput
              v-model="positionKeyword"
              name="historyPosition"
              placeholder="按目标岗位筛选，例如：Java 后端 / AI 应用…"
              clearable
              clear-label="清空岗位筛选"
              data-testid="history-position-input"
              @keydown.enter="handleApplyFilters"
            >
              <template #start><Search :size="15" aria-hidden="true" /></template>
            </GlassInput>
          </div>

          <div class="flex flex-wrap items-center gap-2">
            <button
              type="button"
              class="is-nav-pill"
              :class="{
                'border-[var(--is-accent-primary)] text-[var(--is-accent-primary)]':
                  showDatePanel || Boolean(startDate || endDate),
              }"
              data-testid="toggle-date-reel-btn"
              @click="showDatePanel = !showDatePanel"
            >
              <CalendarRange :size="14" aria-hidden="true" />
              <span>
                {{
                  startDate || endDate
                    ? `${startDate || '不限'} 至 ${endDate || '不限'}`
                    : '日期滚轮筛选'
                }}
              </span>
            </button>

            <button
              type="button"
              class="is-nav-pill is-nav-pill--primary"
              data-testid="apply-history-filter-btn"
              @click="handleApplyFilters"
            >
              查询
            </button>

            <button
              v-if="positionKeyword || statusFilter !== 'ALL' || startDate || endDate"
              type="button"
              class="is-nav-pill"
              @click="handleResetFilters"
            >
              <RotateCcw :size="13" aria-hidden="true" />
              <span>重置</span>
            </button>
          </div>
        </div>

        <GlassTabs
          :model-value="statusFilter"
          :options="statusTabs"
          label="按面试状态筛选"
          size="sm"
          @update:model-value="handleStatusTabChange"
        />

        <!-- 折叠式 GlassDateReel 起止日期滚轮 -->
        <div
          v-if="showDatePanel"
          class="grid gap-4 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4 sm:grid-cols-2"
          data-testid="history-date-reel-panel"
        >
          <div class="space-y-1.5">
            <div class="flex items-center justify-between text-xs font-semibold text-[var(--is-text-secondary)]">
              <span>起始日期</span>
              <button
                v-if="startDate"
                type="button"
                class="cursor-pointer border-0 bg-transparent p-0 text-[11px] text-[var(--is-accent-primary)]"
                @click="startDate = null"
              >
                清除
              </button>
            </div>
            <GlassDateReel
              v-model="startDate"
              label="筛选起始日期"
              mode="date"
              :start-year="currentYear - 2"
              :end-year="currentYear + 1"
            />
          </div>

          <div class="space-y-1.5">
            <div class="flex items-center justify-between text-xs font-semibold text-[var(--is-text-secondary)]">
              <span>截止日期</span>
              <button
                v-if="endDate"
                type="button"
                class="cursor-pointer border-0 bg-transparent p-0 text-[11px] text-[var(--is-accent-primary)]"
                @click="endDate = null"
              >
                清除
              </button>
            </div>
            <GlassDateReel
              v-model="endDate"
              label="筛选截止日期"
              mode="date"
              :start-year="currentYear - 2"
              :end-year="currentYear + 1"
            />
          </div>
        </div>
      </div>
    </GlassCard>

    <!-- 时间轴分组列表（今天 / 昨天 / 7 天内 / 更早） -->
    <div v-if="timelineGroups.length" class="space-y-5" data-testid="history-timeline-groups">
      <GlassCard
        v-for="group in timelineGroups"
        :key="group.key"
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-3.5 rounded-3xl p-5 sm:p-6"
        :data-testid="`history-group-${group.key}`"
      >
        <div class="flex items-center justify-between">
          <div class="flex items-center gap-2">
            <span class="size-2 rounded-full bg-[var(--is-accent-primary)]" />
            <h2 class="m-0 font-display text-base font-extrabold">{{ group.label }}</h2>
            <span class="rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_8%,transparent)] px-2 py-0.5 text-xs font-semibold tabular-nums">
              {{ group.records.length }} 场
            </span>
          </div>
          <span class="hidden text-xs text-[var(--is-text-muted)] sm:inline">
            支持左滑条目或点击右侧按钮查看报告、导出 Markdown 与删除
          </span>
        </div>

        <GlassSwipeList
          :items="group.swipeItems"
          :aria-label="`${group.label}面试记录`"
          exit-animation="liquid"
          :gap="12"
          :radius="20"
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          open-label="展开快捷操作"
          close-label="收起快捷操作"
          @action="handleSwipeAction"
        >
          <template #trailing="{ item }">
            <div
              v-if="recordMap.get(Number(item.id))"
              class="flex flex-wrap items-center gap-1.5"
            >
              <span
                class="hidden rounded-full border px-2.5 py-0.5 text-[11px] font-bold md:inline-flex"
                :class="statusMeta(recordMap.get(Number(item.id))!.status).cls"
              >
                {{ statusMeta(recordMap.get(Number(item.id))!.status).label }}
              </span>

              <!-- 进行中会话：进入面试舱 -->
              <button
                v-if="!isTerminalSessionStatus(recordMap.get(Number(item.id))!.status)"
                type="button"
                class="is-nav-pill is-nav-pill--primary"
                :data-testid="`resume-interview-${item.id}`"
                @click.stop="router.push(`/interviews/${item.id}`)"
              >
                <Play :size="12" aria-hidden="true" />
                <span>继续面试</span>
              </button>

              <!-- 可查看评估报告 -->
              <template v-else-if="canOpenReport(recordMap.get(Number(item.id))!)">
                <button
                  type="button"
                  class="is-nav-pill"
                  :data-testid="`open-report-${item.id}`"
                  @click.stop="router.push(`/interviews/${item.id}/report`)"
                >
                  <FileBarChart2 :size="13" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
                  <span>评估报告</span>
                </button>

                <button
                  type="button"
                  class="is-nav-pill"
                  :disabled="exportingId === Number(item.id)"
                  :data-testid="`export-md-${item.id}`"
                  @click.stop="handleExportMarkdown(recordMap.get(Number(item.id))!)"
                >
                  <Download :size="13" aria-hidden="true" />
                  <span class="hidden sm:inline">
                    {{ exportingId === Number(item.id) ? '导出中…' : '导出 MD' }}
                  </span>
                </button>
              </template>

              <!-- 未产生报告的异常/空终止会话：查看会话详情 -->
              <button
                v-else
                type="button"
                class="is-nav-pill"
                @click.stop="router.push(`/interviews/${item.id}`)"
              >
                <span>会话详情</span>
              </button>

              <button
                type="button"
                class="is-nav-pill text-rose-600 dark:text-rose-400"
                aria-label="删除该场面试记录"
                :data-testid="`delete-interview-${item.id}`"
                @click.stop="askDeleteInterview(recordMap.get(Number(item.id))!)"
              >
                <Trash2 :size="13" aria-hidden="true" />
              </button>
            </div>
          </template>
        </GlassSwipeList>
      </GlassCard>

      <!-- 分页条 -->
      <div
        v-if="totalPages > 1"
        class="flex items-center justify-center gap-3 pt-2"
      >
        <button
          type="button"
          class="is-nav-pill"
          :disabled="currentPage <= 1 || loading"
          @click="fetchHistory(currentPage - 1)"
        >
          <ChevronLeft :size="14" aria-hidden="true" />
          <span>上一页</span>
        </button>
        <span class="text-xs font-semibold text-[var(--is-text-secondary)] tabular-nums">
          第 {{ currentPage }} / {{ totalPages }} 页
        </span>
        <button
          type="button"
          class="is-nav-pill"
          :disabled="currentPage >= totalPages || loading"
          @click="fetchHistory(currentPage + 1)"
        >
          <span>下一页</span>
          <ChevronRight :size="14" aria-hidden="true" />
        </button>
      </div>
    </div>

    <EmptyStateCard
      v-else
      :title="loading ? '正在同步面试历史档案…' : '暂无符合条件的模拟面试记录'"
      description="发起一场 AI 模拟面试后，你的综合得分、多维能力雷达图与逐题问答快照都会自动沉淀到这里。"
      action-label="立即开启 AI 模拟面试"
      @action="router.push('/interviews/new')"
    />

    <!-- 删除确认弹窗 -->
    <GlassDialog
      v-model="deleteDialogOpen"
      alert
      title="彻底删除面试档案"
      description="删除后将永久销毁该场面试的原始 JD、简历快照、逐题作答记录与评估报告，此操作不可恢复。"
      confirm-label="关闭"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
    >
      <div v-if="deleteTarget" class="py-2 text-xs text-[var(--is-text-secondary)]">
        即将删除：<strong class="text-[var(--is-text-primary)]">{{ deleteTarget.position || '未命名技术岗位' }}（会话 #{{ deleteTarget.id }}）</strong>
      </div>
      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" @click="deleteDialogOpen = false">保留档案</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="deleting"
            class="bg-rose-600 text-white"
            data-testid="confirm-delete-history-btn"
            @click="confirmDeleteInterview"
          >
            {{ deleting ? '删除中…' : '确认永久删除' }}
          </GlassButton>
        </div>
      </template>
    </GlassDialog>
  </section>
</template>
