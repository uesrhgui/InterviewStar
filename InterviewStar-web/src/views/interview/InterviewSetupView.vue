<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  GlassButton,
  GlassCard,
  GlassCheckbox,
  GlassInput,
  GlassRadioGroup,
  GlassSlider,
  GlassTabs,
  toast,
} from '@thegw/liquidglass-vue'
import {
  AlertTriangle,
  ArrowRight,
  BookOpen,
  CheckCircle2,
  Crown,
  FileText,
  FileUp,
  Link2,
  Lock,
  Mic,
  SlidersHorizontal,
  Sparkles,
  Wand2,
  X,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import { createInterview } from '@/api/interviews'
import { getMembershipStatus } from '@/api/membership'
import { listBanks } from '@/api/questions'
import type { MembershipStatus, QuestionBank } from '@/api/types'
import QuotaRingSvg from '@/components/charts/QuotaRingSvg.vue'
import { LOGIN_SWEEP_COLORS, useSweepNavigation } from '@/composables/useSweepNavigation'
import {
  INTERVIEWER_STYLES,
  INTERVIEW_PRESETS,
  saveInterviewPreference,
  type InterviewPreset,
  type InterviewerStyle,
} from '@/mocks/interviewPresets'
import { useAppearanceStore } from '@/stores/appearance'

const MAX_DOC_BYTES = 16 * 1024 * 1024
const ACCEPTED_EXT_RE = /\.(pdf|docx|txt|md)$/i

const router = useRouter()
const appearance = useAppearanceStore()
const { navigateWithSweep } = useSweepNavigation()

const loadingInit = ref(true)
const submitting = ref(false)
const submitWrapRef = ref<HTMLElement | null>(null)

const jdInputMode = ref<'text' | 'url'>('text')
const jdText = ref('')
const jdUrl = ref('')
const resumeText = ref('')
const jdFileName = ref('')
const jdFilePayload = ref('')
const resumeFileName = ref('')
const resumeFilePayload = ref('')
const activePresetId = ref('')

const officialBanks = ref<QuestionBank[]>([])
const personalBanks = ref<QuestionBank[]>([])
const selectedBankIds = ref<number[]>([])
const bankScopeTab = ref<string | null>('all')

const membership = ref<MembershipStatus | null>(null)
const quotaExceeded42901 = ref(false)

// E4 前端先行偏好
const selectedStyle = ref<string | null>('strict')
const targetQuestions = ref(6)

const jdInputRef = ref<HTMLInputElement | null>(null)
const resumeInputRef = ref<HTMLInputElement | null>(null)

const allBanks = computed<QuestionBank[]>(() => {
  const map = new Map<number, QuestionBank>()
  for (const bank of [...officialBanks.value, ...personalBanks.value]) {
    map.set(bank.id, bank)
  }
  return Array.from(map.values())
})

const displayedBanks = computed<QuestionBank[]>(() => {
  if (bankScopeTab.value === 'official') return officialBanks.value
  if (bankScopeTab.value === 'mine') return personalBanks.value
  return allBanks.value
})

const accessibleBanks = computed(() =>
  allBanks.value.filter((bank) => bank.accessible !== false),
)

const quotaExhausted = computed(() => {
  if (quotaExceeded42901.value) return true
  if (!membership.value) return false
  return !membership.value.unlimited && membership.value.monthlyInterviewRemaining <= 0
})

const HTTP_URL_RE = /^https?:\/\/\S+$/i

const effectiveJd = computed(() => {
  if (jdFilePayload.value) return jdFilePayload.value
  if (jdInputMode.value === 'url') return jdUrl.value.trim()
  return jdText.value.trim()
})
const effectiveResume = computed(() => resumeFilePayload.value || resumeText.value.trim())

const isJdUrlDetected = computed(() => HTTP_URL_RE.test(effectiveJd.value))

const step1Ready = computed(() => Boolean(effectiveJd.value && effectiveResume.value))

const bankTabOptions = computed(() => [
  { value: 'all', label: `全部题库 (${allBanks.value.length})` },
  { value: 'official', label: `官方精选 (${officialBanks.value.length})` },
  { value: 'mine', label: `我的题库 (${personalBanks.value.length})` },
])

function isBankLocked(bank: QuestionBank): boolean {
  return bank.accessible === false
}

function toggleBank(bank: QuestionBank, nextChecked?: boolean) {
  if (isBankLocked(bank)) return
  const exists = selectedBankIds.value.includes(bank.id)
  const shouldSelect = typeof nextChecked === 'boolean' ? nextChecked : !exists
  if (shouldSelect && !exists) {
    selectedBankIds.value = [...selectedBankIds.value, bank.id]
  } else if (!shouldSelect && exists) {
    selectedBankIds.value = selectedBankIds.value.filter((id) => id !== bank.id)
  }
}

function selectAllAccessibleBanks() {
  selectedBankIds.value = accessibleBanks.value.map((b) => b.id)
}

function clearSelectedBanks() {
  selectedBankIds.value = []
}

function applyPreset(preset: InterviewPreset) {
  activePresetId.value = preset.id
  jdInputMode.value = 'text'
  jdUrl.value = ''
  jdFileName.value = ''
  jdFilePayload.value = ''
  resumeFileName.value = ''
  resumeFilePayload.value = ''
  jdText.value = preset.jd
  resumeText.value = preset.resume
  toast({
    title: `已填入「${preset.role}」模板`,
    description: '你可直接按个人真实项目经历增删调整，随后开启模拟面试。',
    type: 'success',
  })
}

function readFileAsEncodedPayload(
  file: File,
  kind: 'jd' | 'resume',
) {
  if (!ACCEPTED_EXT_RE.test(file.name)) {
    toast({
      title: '文件格式不支持',
      description: '仅支持上传 PDF、DOCX、TXT 或 Markdown (.md) 文档。',
      type: 'error',
    })
    return
  }
  if (file.size > MAX_DOC_BYTES) {
    toast({
      title: '文档体积超出上限',
      description: '单个 JD 或简历文件请控制在 16MB 以内。',
      type: 'error',
    })
    return
  }

  const reader = new FileReader()
  reader.onload = () => {
    const raw = typeof reader.result === 'string' ? reader.result : ''
    const commaIdx = raw.indexOf(',')
    const base64 = commaIdx >= 0 ? raw.slice(commaIdx + 1) : raw
    const encoded = `[FILE:${file.name}]${base64}`
    if (kind === 'jd') {
      jdInputMode.value = 'text'
      jdUrl.value = ''
      jdFileName.value = file.name
      jdFilePayload.value = encoded
    } else {
      resumeFileName.value = file.name
      resumeFilePayload.value = encoded
    }
    toast({
      title: `${kind === 'jd' ? '岗位 JD' : '个人简历'}文档已就绪`,
      description: `已载入 ${file.name}，创建面试时将由后端解析引擎自动提取文本。`,
      type: 'success',
    })
  }
  reader.onerror = () => {
    toast({
      title: '读取文件失败',
      description: '请重新选择文件或直接粘贴文本内容。',
      type: 'error',
    })
  }
  reader.readAsDataURL(file)
}

function handleFileChange(event: Event, kind: 'jd' | 'resume') {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (file) {
    readFileAsEncodedPayload(file, kind)
  }
  input.value = ''
}

function handleDropFile(event: DragEvent, kind: 'jd' | 'resume') {
  event.preventDefault()
  const file = event.dataTransfer?.files?.[0]
  if (file) {
    readFileAsEncodedPayload(file, kind)
  }
}

function clearUploadedFile(kind: 'jd' | 'resume') {
  if (kind === 'jd') {
    jdFileName.value = ''
    jdFilePayload.value = ''
  } else {
    resumeFileName.value = ''
    resumeFilePayload.value = ''
  }
}

async function loadInitialResources() {
  loadingInit.value = true
  try {
    const [officialRes, personalRes, memberRes] = await Promise.allSettled([
      listBanks('OFFICIAL', '', 1, 50),
      listBanks('MINE', '', 1, 50),
      getMembershipStatus(),
    ])
    if (officialRes.status === 'fulfilled') {
      officialBanks.value = officialRes.value.records ?? []
    }
    if (personalRes.status === 'fulfilled') {
      personalBanks.value = personalRes.value.records ?? []
    }
    if (memberRes.status === 'fulfilled') {
      membership.value = memberRes.value
    }
  } finally {
    loadingInit.value = false
  }
}

async function handleCreateInterview() {
  if (submitting.value) return

  if (quotaExhausted.value) {
    toast({
      title: '本月 AI 面试额度已用完',
      description: '开通或续费会员即可解锁每月 3 次深度模拟面试与 VIP 专享题库。',
      type: 'error',
    })
    return
  }

  if (jdInputMode.value === 'url' && !jdFilePayload.value && !HTTP_URL_RE.test(jdUrl.value.trim())) {
    toast({
      title: '岗位 URL 格式不正确',
      description: '请输入以 http:// 或 https:// 开头的公网招聘页面链接。',
      type: 'error',
    })
    return
  }

  if (!effectiveJd.value || !effectiveResume.value) {
    toast({
      title: '请完善岗位 JD 与个人简历',
      description: 'JD 支持粘贴文本、输入招聘网页 URL 或上传文档；简历支持粘贴文本或上传文档。',
      type: 'error',
    })
    return
  }

  submitting.value = true
  try {
    const interviewId = await createInterview({
      jd: effectiveJd.value,
      resume: effectiveResume.value,
      selectedBankIds: selectedBankIds.value,
    })

    const activePreset = INTERVIEW_PRESETS.find((item) => item.id === activePresetId.value)
    saveInterviewPreference(interviewId, {
      style: (selectedStyle.value as InterviewerStyle) || 'strict',
      targetQuestions: targetQuestions.value,
      presetId: activePreset?.id,
      role: activePreset?.role,
      savedAt: new Date().toISOString(),
    })

    const triggerEl = submitWrapRef.value?.querySelector('button') ?? submitWrapRef.value
    await navigateWithSweep(`/interviews/${interviewId}`, {
      trigger: triggerEl,
      from: 'center',
      colors: LOGIN_SWEEP_COLORS,
    })
  } catch (err) {
    if (err instanceof ApiError && (err.code === 42901 || err.status === 429)) {
      quotaExceeded42901.value = true
      void getMembershipStatus()
        .then((latest) => {
          membership.value = latest
        })
        .catch(() => undefined)
      toast({
        title: '本月 AI 面试额度已用完（42901）',
        description: err.message || '升级会员可享每月 3 次模拟面试额度。',
        type: 'error',
      })
      return
    }
    const msg =
      err instanceof ApiError
        ? `${err.message}${err.traceId ? ` (${err.traceId.slice(0, 8)})` : ''}`
        : err instanceof Error
          ? err.message
          : '创建模拟面试失败，请稍后重试'
    toast({
      title: '创建模拟面试失败',
      description: msg,
      type: 'error',
    })
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  void loadInitialResources()
})
</script>

<template>
  <section class="mx-auto max-w-6xl space-y-6 pb-8">
    <!-- 顶部英雄区 + 月度真实额度环 -->
    <div class="grid gap-6 lg:grid-cols-[1.35fr_0.65fr]">
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex flex-col justify-between gap-5 rounded-3xl p-6 sm:p-7"
      >
        <div class="space-y-3">
          <div class="flex flex-wrap items-center gap-2">
            <span class="inline-flex items-center rounded-full bg-[var(--is-accent-primary)] px-3 py-1 text-xs font-bold text-white shadow-xs">
              AI 面试筹备舱
            </span>
            <span class="rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-2.5 py-0.5 text-xs font-medium text-[var(--is-text-secondary)]">
              8 阶段状态图编排 · 一次性安全票据
            </span>
          </div>

          <h1 class="m-0 font-display text-2xl font-extrabold tracking-tight sm:text-3xl">
            定制你的专属 AI 技术模拟面试
          </h1>
          <p class="m-0 text-sm leading-relaxed text-[var(--is-text-secondary)]">
            面试官将结合你的目标岗位 JD、项目简历与所选题库进行双路混合召回，动态调整追问深度并逐题输出真实要点评分，绝不伪造参考答案与分数。
          </p>
        </div>

        <!-- 三步引导指示条 -->
        <div class="grid gap-2.5 sm:grid-cols-3">
          <div
            class="flex items-center gap-2.5 rounded-2xl border px-3.5 py-2.5 text-xs font-semibold"
            :class="
              step1Ready
                ? 'border-emerald-500/35 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                : 'border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] text-[var(--is-text-primary)]'
            "
          >
            <CheckCircle2 v-if="step1Ready" :size="15" class="shrink-0 text-emerald-500" aria-hidden="true" />
            <FileText v-else :size="15" class="shrink-0 text-[var(--is-accent-primary)]" aria-hidden="true" />
            <span>1. 填写 JD 与个人简历</span>
          </div>
          <div class="flex items-center gap-2.5 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-3.5 py-2.5 text-xs font-semibold">
            <BookOpen :size="15" class="shrink-0 text-[var(--is-accent-cyan)]" aria-hidden="true" />
            <span>
              2. 限定题库（{{ selectedBankIds.length ? `已选 ${selectedBankIds.length} 个` : '默认全部可见' }}）
            </span>
          </div>
          <div class="flex items-center gap-2.5 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-3.5 py-2.5 text-xs font-semibold">
            <Mic :size="15" class="shrink-0 text-[var(--is-accent-teal)]" aria-hidden="true" />
            <span>3. 设定风格并扫幕进舱</span>
          </div>
        </div>
      </GlassCard>

      <!-- 右侧：真实月度额度卡片 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="flex items-center justify-between gap-4 rounded-3xl p-6"
        data-testid="setup-quota-card"
      >
        <div class="space-y-2">
          <div class="flex items-center gap-1.5 text-xs font-semibold text-[var(--is-accent-cyan)]">
            <Crown :size="14" aria-hidden="true" />
            <span>{{ membership?.usageMonth || '本月' }} AI 面试额度</span>
          </div>

          <div class="font-display text-lg font-extrabold">
            <template v-if="membership?.unlimited">管理员尊享不限次</template>
            <template v-else-if="membership">
              剩余 {{ membership.monthlyInterviewRemaining }} / {{ membership.monthlyInterviewLimit }} 次
            </template>
            <template v-else>正在同步额度…</template>
          </div>

          <p class="m-0 text-xs leading-relaxed text-[var(--is-text-muted)]">
            <template v-if="membership?.unlimited">
              创建模拟面试不消耗会员月度配额。
            </template>
            <template v-else-if="membership">
              普通用户 1 次/月，VIP 会员 {{ membership.memberMonthlyInterviews || 3 }} 次/月；已用
              {{ membership.monthlyInterviewUsed }} 次。
            </template>
            <template v-else>实时读取个人额度与会员权益状态。</template>
          </p>

          <button
            v-if="membership && !membership.unlimited && !membership.memberActive"
            type="button"
            class="is-nav-pill mt-1"
            data-testid="setup-upgrade-link"
            @click="router.push('/membership')"
          >
            <Sparkles :size="13" class="text-amber-500" aria-hidden="true" />
            <span>{{ quotaExhausted ? '立即开通会员' : '升级会员享 3 次/月' }}</span>
          </button>
        </div>

        <QuotaRingSvg
          :used="membership?.monthlyInterviewUsed ?? 0"
          :limit="membership?.monthlyInterviewLimit ?? 1"
          :unlimited="Boolean(membership?.unlimited)"
          :size="96"
        />
      </GlassCard>
    </div>

    <!-- 42901 月度额度耗尽升级引导横幅 -->
    <GlassCard
      v-if="quotaExhausted"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="rounded-3xl border border-amber-500/35 p-5 sm:p-6"
      data-testid="quota-exhausted-banner"
    >
      <div class="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div class="flex items-start gap-3.5">
          <span class="grid size-10 shrink-0 place-items-center rounded-2xl bg-amber-500/15 text-amber-600 dark:text-amber-300">
            <AlertTriangle :size="20" aria-hidden="true" />
          </span>
          <div class="space-y-1">
            <div class="flex flex-wrap items-center gap-2">
              <strong class="text-sm font-bold sm:text-base">本月 AI 模拟面试额度已用完（42901）</strong>
              <span class="rounded-full bg-amber-500/15 px-2.5 py-0.5 text-[11px] font-bold text-amber-700 dark:text-amber-300">
                月度配额保护
              </span>
            </div>
            <p class="m-0 text-xs leading-relaxed text-[var(--is-text-secondary)]">
              你仍可无限次浏览已解锁题库与历史面试报告；升级为面试星 VIP 会员可立即提升至每月
              {{ membership?.memberMonthlyInterviews ?? 3 }} 次 AI 深度模拟面试并解锁全部专享题库。
            </p>
          </div>
        </div>

        <GlassButton
          material="tinted"
          size="md"
          class="shrink-0 bg-amber-600 text-white"
          data-testid="quota-go-membership-btn"
          @click="router.push('/membership')"
        >
          前往会员中心升级
          <template #icon><ArrowRight :size="15" aria-hidden="true" /></template>
        </GlassButton>
      </div>
    </GlassCard>

    <!-- 第一步：E4 热门岗位模板库 + JD / 简历双栏输入与文件上传 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-5 rounded-3xl p-6 sm:p-7"
    >
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div class="flex items-center gap-2">
            <h2 class="m-0 font-display text-lg font-bold">第一步 · 目标岗位 JD 与个人简历</h2>
            <span class="rounded-full bg-[color-mix(in_srgb,var(--is-accent-primary)_14%,transparent)] px-2.5 py-0.5 text-[11px] font-semibold text-[var(--is-accent-primary)]">
              仅用于当次分析，删除面试即彻底销毁原文
            </span>
          </div>
          <p class="m-0 mt-1 text-xs text-[var(--is-text-muted)]">
            支持粘贴文本、输入公网招聘页面 URL 自动抓取提炼、拖拽上传 PDF / DOCX / MD / TXT，或点击下方模板一键体验。
          </p>
        </div>
      </div>

      <!-- E4 热门岗位模板快捷条 -->
      <div class="space-y-2">
        <div class="flex items-center gap-2 text-xs font-semibold text-[var(--is-text-secondary)]">
          <Wand2 :size="13" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <span>热门岗位一键模板</span>
          <span class="rounded-full border border-[var(--is-border-subtle)] px-2 py-0.5 text-[10px] font-medium text-[var(--is-text-muted)]">
            本地预设模板
          </span>
        </div>

        <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <button
            v-for="preset in INTERVIEW_PRESETS"
            :key="preset.id"
            type="button"
            class="flex cursor-pointer flex-col items-start gap-1.5 rounded-2xl border p-3.5 text-left transition-colors"
            :class="
              activePresetId === preset.id
                ? 'border-[var(--is-accent-primary)] bg-[color-mix(in_srgb,var(--is-accent-primary)_12%,var(--is-surface-paper))]'
                : 'border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] hover:border-[color-mix(in_srgb,var(--is-accent-primary)_40%,var(--is-border-subtle))]'
            "
            :data-testid="`preset-${preset.id}`"
            @click="applyPreset(preset)"
          >
            <div class="flex w-full items-center justify-between gap-2">
              <span class="rounded-full bg-[color-mix(in_srgb,var(--is-accent-primary)_15%,transparent)] px-2 py-0.5 text-[11px] font-bold text-[var(--is-accent-primary)]">
                {{ preset.tag }}
              </span>
              <span class="text-[11px] font-medium text-[var(--is-accent-primary)]">一键填入</span>
            </div>
            <strong class="text-xs font-bold text-[var(--is-text-primary)]">{{ preset.role }}</strong>
            <span class="line-clamp-2 text-[11px] leading-relaxed text-[var(--is-text-muted)]">
              {{ preset.summary }}
            </span>
          </button>
        </div>
      </div>

      <!-- 双栏：目标 JD & 个人简历 -->
      <div class="grid gap-6 lg:grid-cols-2">
        <!-- 目标岗位 JD -->
        <div class="space-y-2.5">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <label for="setup-jd-textarea" class="text-sm font-bold text-[var(--is-text-primary)]">
              目标岗位 JD <span class="text-rose-500">*</span>
            </label>
            <input
              ref="jdInputRef"
              type="file"
              accept=".pdf,.docx,.txt,.md"
              class="hidden"
              data-testid="jd-file-input"
              @change="handleFileChange($event, 'jd')"
            />
            <div class="flex flex-wrap items-center gap-1.5">
              <button
                type="button"
                class="is-nav-pill"
                :class="{
                  'border-[var(--is-accent-primary)] text-[var(--is-accent-primary)]':
                    !jdFileName && jdInputMode === 'text',
                }"
                data-testid="jd-mode-text-btn"
                @click="
                  clearUploadedFile('jd');
                  jdInputMode = 'text'
                "
              >
                <FileText :size="13" aria-hidden="true" />
                <span>文本粘贴</span>
              </button>
              <button
                type="button"
                class="is-nav-pill"
                :class="{
                  'border-[var(--is-accent-primary)] text-[var(--is-accent-primary)]':
                    !jdFileName && jdInputMode === 'url',
                }"
                data-testid="jd-mode-url-btn"
                @click="
                  clearUploadedFile('jd');
                  jdInputMode = 'url'
                "
              >
                <Link2 :size="13" aria-hidden="true" />
                <span>URL 解析岗位</span>
              </button>
              <button
                type="button"
                class="is-nav-pill"
                @click="jdInputRef?.click()"
              >
                <FileUp :size="13" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
                <span>上传文档</span>
              </button>
            </div>
          </div>

          <div
            v-if="jdFileName"
            class="flex items-center justify-between gap-3 rounded-2xl border border-emerald-500/35 bg-emerald-500/10 px-4 py-3 text-xs"
            data-testid="jd-file-chip"
          >
            <div class="flex min-w-0 items-center gap-2 font-semibold text-emerald-700 dark:text-emerald-300">
              <CheckCircle2 :size="15" class="shrink-0" aria-hidden="true" />
              <span class="truncate">已载入文档：{{ jdFileName }}</span>
            </div>
            <button
              type="button"
              class="inline-flex shrink-0 cursor-pointer items-center gap-1 rounded-full border border-emerald-500/30 bg-transparent px-2.5 py-1 text-[11px] font-semibold text-emerald-700 dark:text-emerald-300"
              @click="clearUploadedFile('jd')"
            >
              <X :size="12" aria-hidden="true" />
              <span>改用文本</span>
            </button>
          </div>

          <!-- URL 解析岗位模式 -->
          <div
            v-else-if="jdInputMode === 'url'"
            class="is-paper-reading flex min-h-[196px] flex-col justify-between gap-3 p-4"
            data-testid="jd-url-panel"
          >
            <div class="space-y-3">
              <GlassInput
                v-model="jdUrl"
                name="jdUrl"
                type="text"
                label="公网招聘职位链接（HTTP / HTTPS）"
                placeholder="https://example.com/jobs/java-backend-engineer"
                clearable
                clear-label="清空岗位链接"
                data-testid="setup-jd-url-input"
              >
                <template #start><Link2 :size="15" aria-hidden="true" /></template>
              </GlassInput>

              <p class="m-0 text-xs leading-relaxed text-[var(--is-text-secondary)]">
                提交创建面试时，后端 <code class="font-mono">InterviewInputLoader</code> 将通过防 SSRF 公网固定地址校验抓取页面正文，并由大模型自动提炼岗位职责与技术要求。
              </p>
            </div>

            <p class="m-0 text-[11px] text-[var(--is-text-muted)]">
              提示：需为无需登录即可访问的公网页面（自动拦截内网/环回地址）；若目标招聘站启用了反爬登录墙，建议直接复制文本粘贴或上传 PDF。
            </p>
          </div>

          <div
            v-else
            class="space-y-1.5"
            @dragover.prevent
            @drop="handleDropFile($event, 'jd')"
          >
            <textarea
              id="setup-jd-textarea"
              v-model="jdText"
              rows="8"
              placeholder="粘贴目标岗位的职责描述与任职要求、直接粘贴 https:// 招聘网页链接，或将 PDF / DOCX / MD / TXT 文件拖入此处…"
              class="is-paper-reading w-full resize-y p-3.5 text-xs leading-relaxed text-[var(--is-text-primary)] outline-none focus:border-[var(--is-accent-primary)] sm:text-sm"
              data-testid="setup-jd-input"
            />
            <div
              v-if="isJdUrlDetected"
              class="flex items-center gap-1.5 text-xs font-medium text-emerald-600 dark:text-emerald-400"
            >
              <Link2 :size="13" aria-hidden="true" />
              <span>已识别为公网 URL 链接，创建面试时后端将自动抓取网页并提炼岗位 JD</span>
            </div>
          </div>
        </div>

        <!-- 个人简历 -->
        <div class="space-y-2.5">
          <div class="flex items-center justify-between gap-2">
            <label for="setup-resume-textarea" class="text-sm font-bold text-[var(--is-text-primary)]">
              个人简历与核心项目 <span class="text-rose-500">*</span>
            </label>
            <input
              ref="resumeInputRef"
              type="file"
              accept=".pdf,.docx,.txt,.md"
              class="hidden"
              data-testid="resume-file-input"
              @change="handleFileChange($event, 'resume')"
            />
            <button
              type="button"
              class="is-nav-pill"
              @click="resumeInputRef?.click()"
            >
              <FileUp :size="13" class="text-[var(--is-accent-teal)]" aria-hidden="true" />
              <span>上传简历文档</span>
            </button>
          </div>

          <div
            v-if="resumeFileName"
            class="flex items-center justify-between gap-3 rounded-2xl border border-emerald-500/35 bg-emerald-500/10 px-4 py-3 text-xs"
            data-testid="resume-file-chip"
          >
            <div class="flex min-w-0 items-center gap-2 font-semibold text-emerald-700 dark:text-emerald-300">
              <CheckCircle2 :size="15" class="shrink-0" aria-hidden="true" />
              <span class="truncate">已载入简历：{{ resumeFileName }}</span>
            </div>
            <button
              type="button"
              class="inline-flex shrink-0 cursor-pointer items-center gap-1 rounded-full border border-emerald-500/30 bg-transparent px-2.5 py-1 text-[11px] font-semibold text-emerald-700 dark:text-emerald-300"
              @click="clearUploadedFile('resume')"
            >
              <X :size="12" aria-hidden="true" />
              <span>改用文本</span>
            </button>
          </div>

          <div
            v-else
            @dragover.prevent
            @drop="handleDropFile($event, 'resume')"
          >
            <textarea
              id="setup-resume-textarea"
              v-model="resumeText"
              rows="8"
              placeholder="粘贴你的技术栈、项目架构细节与量化成果，或直接将简历 PDF / DOCX 拖入此处…"
              class="is-paper-reading w-full resize-y p-3.5 text-xs leading-relaxed text-[var(--is-text-primary)] outline-none focus:border-[var(--is-accent-primary)] sm:text-sm"
              data-testid="setup-resume-input"
            />
          </div>
        </div>
      </div>
    </GlassCard>

    <!-- 第二步：题库检索范围（含 VIP 锁定权限过滤） -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-5 rounded-3xl p-6 sm:p-7"
    >
      <div class="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
        <div>
          <h2 class="m-0 font-display text-lg font-bold">第二步 · 知识库混合检索范围（可选）</h2>
          <p class="m-0 mt-1 text-xs text-[var(--is-text-muted)]">
            不勾选任何题库时默认在全部当前账号可访问的官方与私人题库中检索；未解锁的 VIP 专享题库已自动过滤锁定。
          </p>
        </div>

        <div class="flex flex-wrap items-center gap-2">
          <button
            type="button"
            class="is-nav-pill"
            :disabled="!accessibleBanks.length"
            @click="selectAllAccessibleBanks"
          >
            全选可用 ({{ accessibleBanks.length }})
          </button>
          <button
            v-if="selectedBankIds.length"
            type="button"
            class="is-nav-pill"
            @click="clearSelectedBanks"
          >
            重置为全部可见
          </button>
        </div>
      </div>

      <GlassTabs
        v-model="bankScopeTab"
        :options="bankTabOptions"
        label="切换题库来源"
        size="sm"
      />

      <div v-if="loadingInit" class="py-6 text-center text-xs text-[var(--is-text-muted)]">
        正在同步可用题库列表…
      </div>

      <div
        v-else-if="!displayedBanks.length"
        class="rounded-2xl border border-dashed border-[var(--is-border-subtle)] px-4 py-7 text-center text-xs text-[var(--is-text-muted)]"
      >
        当前分类暂无题库，可直接进入下一步使用默认知识库或大模型动态出题。
      </div>

      <div v-else class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <div
          v-for="bank in displayedBanks"
          :key="bank.id"
          class="flex items-start justify-between gap-3 rounded-2xl border p-3.5 transition-colors"
          :class="[
            isBankLocked(bank)
              ? 'border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] opacity-70'
              : selectedBankIds.includes(bank.id)
                ? 'border-[var(--is-accent-primary)] bg-[color-mix(in_srgb,var(--is-accent-primary)_10%,var(--is-surface-paper))]'
                : 'border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)]',
          ]"
          :data-testid="`setup-bank-item-${bank.id}`"
        >
          <div class="min-w-0 flex-1">
            <GlassCheckbox
              :model-value="!isBankLocked(bank) && selectedBankIds.includes(bank.id)"
              :label="bank.title"
              :description="bank.ownerType === 'SYSTEM' ? '官方题库' : '我的私人题库'"
              :disabled="isBankLocked(bank)"
              :theme="appearance.theme"
              size="sm"
              @update:model-value="toggleBank(bank, $event)"
            />
          </div>

          <button
            v-if="isBankLocked(bank)"
            type="button"
            class="inline-flex shrink-0 cursor-pointer items-center gap-1 rounded-full bg-amber-500/16 px-2.5 py-1 text-[11px] font-bold text-amber-700 dark:text-amber-300"
            title="点击前往会员中心解锁"
            @click="router.push('/membership')"
          >
            <Lock :size="11" aria-hidden="true" />
            <span>VIP 专享</span>
          </button>
        </div>
      </div>
    </GlassCard>

    <!-- 第三步：E4 面试官风格与时长偏好 + 启动舱门 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-6 rounded-3xl p-6 sm:p-7"
    >
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <SlidersHorizontal :size="17" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <h2 class="m-0 font-display text-lg font-bold">第三步 · 面试官风格与节奏偏好</h2>
        </div>
        <span class="rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-2.5 py-0.5 text-[11px] font-medium text-[var(--is-text-muted)]">
          本地偏好预览 · 待后端参数扩展接入
        </span>
      </div>

      <div class="grid gap-6 lg:grid-cols-[1.15fr_0.85fr]">
        <GlassRadioGroup
          v-model="selectedStyle"
          name="interviewer-style"
          label="提问风格定位"
          size="sm"
          :theme="appearance.theme"
          :options="INTERVIEWER_STYLES"
        />

        <div class="flex flex-col justify-between rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4">
          <GlassSlider
            v-model="targetQuestions"
            label="期望主干题量参考（道）"
            :min="4"
            :max="12"
            :step="1"
            show-value
            :theme="appearance.theme"
          />
          <p class="m-0 mt-3 text-xs leading-relaxed text-[var(--is-text-muted)]">
            实际出题与追问轮次将由后端编排引擎根据岗位复杂度与当次作答得分动态自适应调整；本偏好会同步展示在面试舱顶部状态栏。
          </p>
        </div>
      </div>

      <div class="flex flex-col items-stretch justify-between gap-4 border-t border-[var(--is-border-subtle)] pt-5 sm:flex-row sm:items-center">
        <div class="text-xs text-[var(--is-text-secondary)]">
          <span v-if="quotaExhausted" class="font-semibold text-amber-600 dark:text-amber-300">
            本月可用面试额度为 0，请先升级会员后再发起新面试。
          </span>
          <span v-else>
            准备就绪：将使用一次性 60s WebSocket 票据进入实时面试舱，断线支持 10 分钟无缝重连。
          </span>
        </div>

        <div ref="submitWrapRef" class="shrink-0">
          <GlassButton
            type="button"
            material="tinted"
            size="lg"
            :disabled="submitting || quotaExhausted"
            class="w-full justify-center bg-[var(--is-accent-primary)] px-7 text-white sm:w-auto"
            data-testid="create-interview-submit"
            @click="handleCreateInterview"
          >
            {{ submitting ? '正在构建面试会话…' : '创建并扫幕进入面试舱' }}
            <template #icon><ArrowRight :size="16" aria-hidden="true" /></template>
          </GlassButton>
        </div>
      </div>
    </GlassCard>
  </section>
</template>
