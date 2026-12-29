<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  GlassCard,
  GlassDateReel,
  GlassInput,
  GlassSelect,
  GlassSheet,
  toast,
} from '@thegw/liquidglass-vue'
import {
  AlertTriangle,
  CalendarRange,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Copy,
  Eye,
  FileClock,
  RotateCcw,
  Search,
} from 'lucide-vue-next'
import { listAdminOperationLogs } from '@/api/admin'
import { ApiError } from '@/api/client'
import type { AdminOperationLog } from '@/api/types'
import { useAppearanceStore } from '@/stores/appearance'

const PAGE_SIZE = 15
const currentYear = new Date().getFullYear()

const appearance = useAppearanceStore()

const loading = ref(true)
const logs = ref<AdminOperationLog[]>([])
const total = ref(0)
const currentPage = ref(1)

const keyword = ref('')
const adminAccount = ref('')
const resourceId = ref('')
const actionFilter = ref<string | null>('ALL')
const resourceTypeFilter = ref<string | null>('ALL')
const resultStatusFilter = ref<string | null>('ALL')
const showDateReel = ref(false)
const startDate = ref<string | null>(null)
const endDate = ref<string | null>(null)

// 单条审计详情抽屉
const detailOpen = ref(false)
const detailSnap = ref(0.8)
const selectedLog = ref<AdminOperationLog | null>(null)

const actionOptions = [
  { value: 'ALL', label: '全部操作动作' },
  { value: 'CREATE', label: 'CREATE · 新增创建' },
  { value: 'UPDATE', label: 'UPDATE · 修改配置' },
  { value: 'DELETE', label: 'DELETE · 删除销毁' },
  { value: 'IMPORT', label: 'IMPORT · 文档导入' },
]

const resourceTypeOptions = [
  { value: 'ALL', label: '全部资源类型' },
  { value: 'USER', label: 'USER · 用户账号' },
  { value: 'QUESTION_BANK', label: 'QUESTION_BANK · 官方题库' },
  { value: 'QUESTION', label: 'QUESTION · 官方题目' },
  { value: 'QUESTION_BANK_QUESTION', label: 'QUESTION_BANK_QUESTION · 题库关联' },
]

const resultStatusOptions = [
  { value: 'ALL', label: '全部执行结果' },
  { value: 'SUCCESS', label: 'SUCCESS · 执行成功' },
  { value: 'FAILED', label: 'FAILED · 执行失败' },
]

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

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

async function fetchAuditLogs(page = 1) {
  loading.value = true
  currentPage.value = page
  try {
    const res = await listAdminOperationLogs({
      current: page,
      pageSize: PAGE_SIZE,
      keyword: keyword.value.trim() || undefined,
      adminAccount: adminAccount.value.trim() || undefined,
      resourceId: resourceId.value.trim() || undefined,
      action:
        actionFilter.value && actionFilter.value !== 'ALL' ? actionFilter.value : undefined,
      resourceType:
        resourceTypeFilter.value && resourceTypeFilter.value !== 'ALL'
          ? resourceTypeFilter.value
          : undefined,
      resultStatus:
        resultStatusFilter.value && resultStatusFilter.value !== 'ALL'
          ? resultStatusFilter.value
          : undefined,
      startDate: startDate.value || undefined,
      endDate: endDate.value || undefined,
    })
    logs.value = res.records ?? []
    total.value = Number(res.total ?? logs.value.length)
  } catch (err) {
    toast({
      title: '查询审计日志失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    loading.value = false
  }
}

function handleResetFilters() {
  keyword.value = ''
  adminAccount.value = ''
  resourceId.value = ''
  actionFilter.value = 'ALL'
  resourceTypeFilter.value = 'ALL'
  resultStatusFilter.value = 'ALL'
  startDate.value = null
  endDate.value = null
  showDateReel.value = false
  void fetchAuditLogs(1)
}

function openLogDetail(log: AdminOperationLog) {
  selectedLog.value = log
  detailOpen.value = true
}

async function copyTraceId(traceId?: string) {
  if (!traceId) return
  try {
    if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(traceId)
    }
    toast({
      title: 'TraceId 已复制',
      description: traceId,
      type: 'success',
    })
  } catch {
    toast({
      title: '复制失败，请手动选中复制',
      description: traceId,
      type: 'error',
    })
  }
}

onMounted(() => {
  void fetchAuditLogs(1)
})
</script>

<template>
  <section class="space-y-5 pb-8" data-testid="admin-audit-logs-view">
    <!-- 多维检索与 GlassDateReel 日期筛选控制台 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-4 rounded-3xl p-5 sm:p-6"
    >
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <FileClock :size="18" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <h2 class="m-0 font-display text-base font-bold">不可变管理员写操作审计流</h2>
          <span class="rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_8%,transparent)] px-2.5 py-0.5 text-xs font-semibold tabular-nums" data-testid="audit-total-count">
            共 {{ total }} 条
          </span>
        </div>

        <span class="text-xs text-[var(--is-text-muted)]">
          独立事务落库 · 不记录密码 / JD / 简历等敏感原文
        </span>
      </div>

      <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <GlassInput
          v-model="keyword"
          name="auditKeyword"
          placeholder="关键词 / 请求路径 / TraceId 模糊检索…"
          clearable
          size="sm"
          @keydown.enter="fetchAuditLogs(1)"
        >
          <template #start><Search :size="14" aria-hidden="true" /></template>
        </GlassInput>

        <GlassInput
          v-model="adminAccount"
          name="auditAdminAccount"
          placeholder="管理员账号（如 admin）…"
          clearable
          size="sm"
          @keydown.enter="fetchAuditLogs(1)"
        />

        <GlassInput
          v-model="resourceId"
          name="auditResourceId"
          placeholder="目标资源 ID 精确匹配…"
          clearable
          size="sm"
          @keydown.enter="fetchAuditLogs(1)"
        />

        <GlassSelect
          v-model="actionFilter"
          label="操作动作"
          :options="actionOptions"
          compact
        />

        <GlassSelect
          v-model="resourceTypeFilter"
          label="资源类型"
          :options="resourceTypeOptions"
          compact
        />

        <GlassSelect
          v-model="resultStatusFilter"
          label="执行结果"
          :options="resultStatusOptions"
          compact
        />
      </div>

      <div class="flex flex-wrap items-center justify-between gap-2 pt-1">
        <button
          type="button"
          class="is-nav-pill"
          :class="{
            'border-[var(--is-accent-primary)] text-[var(--is-accent-primary)]':
              showDateReel || Boolean(startDate || endDate),
          }"
          data-testid="audit-toggle-date-btn"
          @click="showDateReel = !showDateReel"
        >
          <CalendarRange :size="14" aria-hidden="true" />
          <span>
            {{
              startDate || endDate
                ? `${startDate || '不限'} 至 ${endDate || '不限'}`
                : '展开日期滚轮筛选'
            }}
          </span>
        </button>

        <div class="flex items-center gap-2">
          <button
            type="button"
            class="is-nav-pill is-nav-pill--primary"
            data-testid="audit-search-btn"
            @click="fetchAuditLogs(1)"
          >
            执行检索
          </button>
          <button type="button" class="is-nav-pill" @click="handleResetFilters">
            <RotateCcw :size="13" aria-hidden="true" />
            <span>重置条件</span>
          </button>
        </div>
      </div>

      <!-- 折叠式 GlassDateReel 起止日期滚轮 -->
      <div
        v-if="showDateReel"
        class="grid gap-4 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4 sm:grid-cols-2"
        data-testid="audit-date-reel-panel"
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
            label="审计起始日期"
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
            label="审计截止日期"
            mode="date"
            :start-year="currentYear - 2"
            :end-year="currentYear + 1"
          />
        </div>
      </div>
    </GlassCard>

    <!-- 审计日志分页数据表 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="overflow-hidden rounded-3xl p-0"
    >
      <div class="overflow-x-auto">
        <table class="w-full border-collapse text-left text-xs">
          <thead>
            <tr class="border-b border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] text-[11px] font-bold uppercase tracking-wider text-[var(--is-text-muted)]">
              <th class="px-5 py-3.5">时间 / ID</th>
              <th class="px-4 py-3.5">管理员</th>
              <th class="px-4 py-3.5">动作 / 目标资源</th>
              <th class="px-4 py-3.5">操作描述与接口路径</th>
              <th class="px-4 py-3.5">结果 / 耗时</th>
              <th class="px-5 py-3.5 text-right">Trace 追踪</th>
            </tr>
          </thead>

          <tbody v-if="logs.length" class="divide-y divide-[var(--is-border-subtle)]">
            <tr
              v-for="item in logs"
              :key="item.id"
              class="transition-colors hover:bg-[color-mix(in_srgb,var(--is-accent-primary)_5%,transparent)]"
              :data-testid="`audit-row-${item.id}`"
            >
              <td class="px-5 py-3.5 font-mono text-[11px]">
                <div class="text-[var(--is-text-primary)]">{{ formatDateTime(item.createdAt) }}</div>
                <div class="text-[var(--is-text-muted)]">#{{ item.id }}</div>
              </td>

              <td class="px-4 py-3.5">
                <strong class="text-[var(--is-text-primary)]">{{ item.adminAccount }}</strong>
                <div class="font-mono text-[11px] text-[var(--is-text-muted)]">UID {{ item.adminId }}</div>
              </td>

              <td class="px-4 py-3.5">
                <div class="flex flex-wrap items-center gap-1.5">
                  <span class="rounded-full px-2 py-0.5 text-[10px] font-bold" :class="actionBadgeClass(item.action)">
                    {{ item.action }}
                  </span>
                  <span class="font-mono text-[11px] font-semibold text-[var(--is-text-secondary)]">
                    {{ item.resourceType }}{{ item.resourceId ? `#${item.resourceId}` : '' }}
                  </span>
                </div>
              </td>

              <td class="max-w-xs px-4 py-3.5">
                <div class="truncate font-medium text-[var(--is-text-primary)]">{{ item.description }}</div>
                <div class="truncate font-mono text-[11px] text-[var(--is-text-muted)]">
                  {{ item.requestMethod }} {{ item.requestPath }}
                </div>
              </td>

              <td class="px-4 py-3.5">
                <div class="flex items-center gap-2">
                  <span
                    class="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-bold"
                    :class="
                      item.resultStatus === 'SUCCESS'
                        ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                        : 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
                    "
                  >
                    <CheckCircle2 v-if="item.resultStatus === 'SUCCESS'" :size="10" aria-hidden="true" />
                    <AlertTriangle v-else :size="10" aria-hidden="true" />
                    <span>{{ item.resultStatus }}</span>
                  </span>
                  <span class="font-mono text-[11px] text-[var(--is-text-muted)] tabular-nums">
                    {{ item.durationMs }}ms
                  </span>
                </div>
              </td>

              <td class="px-5 py-3.5 text-right">
                <div class="inline-flex items-center gap-1.5">
                  <button
                    v-if="item.traceId"
                    type="button"
                    class="is-nav-pill font-mono"
                    :title="`复制 TraceId: ${item.traceId}`"
                    :data-testid="`copy-trace-${item.id}`"
                    @click="copyTraceId(item.traceId)"
                  >
                    <Copy :size="11" aria-hidden="true" />
                    <span>{{ item.traceId.slice(0, 8) }}</span>
                  </button>

                  <button
                    type="button"
                    class="is-nav-pill"
                    :data-testid="`open-audit-detail-${item.id}`"
                    @click="openLogDetail(item)"
                  >
                    <Eye :size="12" aria-hidden="true" />
                    <span>详情</span>
                  </button>
                </div>
              </td>
            </tr>
          </tbody>

          <tbody v-else>
            <tr>
              <td colspan="6" class="px-5 py-12 text-center text-xs text-[var(--is-text-muted)]">
                {{ loading ? '正在检索操作审计日志…' : '未查询到匹配的管理员操作审计记录' }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div
        v-if="totalPages > 1"
        class="flex items-center justify-between border-t border-[var(--is-border-subtle)] px-5 py-3.5 text-xs"
      >
        <span class="text-[var(--is-text-muted)] tabular-nums">
          第 {{ currentPage }} / {{ totalPages }} 页
        </span>
        <div class="flex items-center gap-2">
          <button
            type="button"
            class="is-nav-pill"
            :disabled="currentPage <= 1 || loading"
            @click="fetchAuditLogs(currentPage - 1)"
          >
            <ChevronLeft :size="13" aria-hidden="true" />
            <span>上一页</span>
          </button>
          <button
            type="button"
            class="is-nav-pill"
            :disabled="currentPage >= totalPages || loading"
            @click="fetchAuditLogs(currentPage + 1)"
          >
            <span>下一页</span>
            <ChevronRight :size="13" aria-hidden="true" />
          </button>
        </div>
      </div>
    </GlassCard>

    <!-- GlassSheet 单条审计记录完整详情抽屉 -->
    <GlassSheet
      v-model="detailOpen"
      v-model:snap="detailSnap"
      title="管理员操作审计快照详情"
      description="记录由独立审计事务落库，用于全链路 TraceId 排障与合规追溯。"
      :snap-points="[0.55, 0.88]"
      close-label="关闭详情抽屉"
      handle-label="拖动调整抽屉高度"
      :tint="appearance.dialogTint"
      :blur="appearance.dialogBlur"
      :optics="appearance.dialogOptics"
    >
      <div v-if="selectedLog" class="space-y-4 pb-6 text-xs" data-testid="audit-detail-sheet-body">
        <div class="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4">
          <div class="space-y-1">
            <div class="flex items-center gap-2">
              <span class="rounded-full px-2.5 py-0.5 text-[11px] font-bold" :class="actionBadgeClass(selectedLog.action)">
                {{ selectedLog.action }}
              </span>
              <strong class="text-sm text-[var(--is-text-primary)]">{{ selectedLog.description }}</strong>
            </div>
            <div class="font-mono text-[11px] text-[var(--is-text-muted)]">
              审计流水 #{{ selectedLog.id }} · {{ formatDateTime(selectedLog.createdAt) }}
            </div>
          </div>

          <span
            class="rounded-full px-3 py-1 font-bold"
            :class="
              selectedLog.resultStatus === 'SUCCESS'
                ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                : 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
            "
          >
            {{ selectedLog.resultStatus }}（{{ selectedLog.durationMs }} ms）
          </span>
        </div>

        <div class="grid gap-3 sm:grid-cols-2">
          <div class="rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5">
            <div class="text-[11px] text-[var(--is-text-muted)]">操作管理员</div>
            <div class="mt-1 font-semibold">{{ selectedLog.adminAccount }}（ID: {{ selectedLog.adminId }}）</div>
          </div>

          <div class="rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5">
            <div class="text-[11px] text-[var(--is-text-muted)]">目标资源</div>
            <div class="mt-1 font-mono font-semibold">
              {{ selectedLog.resourceType }} · {{ selectedLog.resourceId || '无特定主键' }}
            </div>
          </div>

          <div class="rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5 sm:col-span-2">
            <div class="text-[11px] text-[var(--is-text-muted)]">HTTP 请求端点</div>
            <div class="mt-1 font-mono font-semibold">
              {{ selectedLog.requestMethod }} {{ selectedLog.requestPath }}
            </div>
          </div>

          <div class="flex items-center justify-between gap-3 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5 sm:col-span-2">
            <div class="min-w-0">
              <div class="text-[11px] text-[var(--is-text-muted)]">全链路 TraceId</div>
              <div class="mt-1 truncate font-mono font-semibold">
                {{ selectedLog.traceId || '未携带 TraceId' }}
              </div>
            </div>
            <button
              v-if="selectedLog.traceId"
              type="button"
              class="is-nav-pill shrink-0"
              data-testid="sheet-copy-trace-btn"
              @click="copyTraceId(selectedLog.traceId)"
            >
              <Copy :size="12" aria-hidden="true" />
              <span>复制 TraceId</span>
            </button>
          </div>

          <div class="rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5">
            <div class="text-[11px] text-[var(--is-text-muted)]">来源 IP 地址</div>
            <div class="mt-1 font-mono">{{ selectedLog.ipAddress || '—' }}</div>
          </div>

          <div class="rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5">
            <div class="text-[11px] text-[var(--is-text-muted)]">客户端 User-Agent</div>
            <div class="mt-1 break-all text-[11px]">{{ selectedLog.userAgent || '—' }}</div>
          </div>
        </div>

        <div
          v-if="selectedLog.errorMessage"
          class="rounded-2xl border border-rose-500/35 bg-rose-500/10 p-4 text-rose-700 dark:text-rose-200"
        >
          <div class="mb-1 font-bold">失败异常摘要</div>
          <div class="font-mono text-[11px] leading-relaxed">{{ selectedLog.errorMessage }}</div>
        </div>
      </div>
    </GlassSheet>
  </section>
</template>
