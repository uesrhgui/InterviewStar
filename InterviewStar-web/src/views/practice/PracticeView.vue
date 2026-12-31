<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  GlassAccordion,
  GlassBadge,
  GlassButton,
  GlassButtonGroup,
  GlassCard,
  GlassSheet,
  GlassSlider,
  GlassTabs,
  toast,
} from '@thegw/liquidglass-vue'
import {
  AlertCircle,
  ArrowLeft,
  BookOpen,
  ChevronLeft,
  ChevronRight,
  Clock,
  Heart,
  Lightbulb,
  NotebookPen,
  Pause,
  Play,
  RotateCcw,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import { getQuestion, listBankQuestions } from '@/api/questions'
import type { PracticeMasteryCode, Question } from '@/api/types'
import EmptyStateCard from '@/components/common/EmptyStateCard.vue'
import MarkdownViewer from '@/components/common/MarkdownViewer.vue'
import { buildPracticeHint } from '@/mocks/practiceHints'
import { useAppearanceStore } from '@/stores/appearance'
import { usePracticeStore } from '@/stores/practice'

const route = useRoute()
const router = useRouter()
const appearance = useAppearanceStore()
const practice = usePracticeStore()

const questionId = computed(() => Number(route.params.id))
const bankId = computed(() => (route.query.bankId ? Number(route.query.bankId) : null))

const loading = ref(true)
const question = ref<Question | null>(null)
const siblings = ref<Question[]>([])
const locked40301 = ref(false)
const notFound = ref(false)

// 参考答案手风琴（默认折叠防剧透）
const openAnswerPanels = ref<string[]>([])

// 底部辅助抽屉（个人云端笔记 + AI 思路提示 + 番茄钟设置）
const sheetOpen = ref(false)
const sheetSnap = ref(0.55)
const sheetTab = ref<string | null>('hint')
const notePreview = ref(false)
const draftNote = ref('')
const savingNote = ref(false)

// E6 番茄专注计时器
const pomodoroMinutes = ref(25)
const remainingSeconds = ref(25 * 60)
const timerRunning = ref(false)
let pomodoroInterval: number | undefined

const currentIndex = computed(() => siblings.value.findIndex((item) => item.id === questionId.value))
const prevQuestion = computed(() => (currentIndex.value > 0 ? siblings.value[currentIndex.value - 1] : null))
const nextQuestion = computed(() =>
  currentIndex.value >= 0 && currentIndex.value < siblings.value.length - 1
    ? siblings.value[currentIndex.value + 1]
    : null,
)

const currentMastery = computed<PracticeMasteryCode>(() => practice.masteryOf(questionId.value))
const isFavorite = computed(() => practice.isFavorited(questionId.value))
const isMistake = computed(() => practice.isMistake(questionId.value))

const hintGuide = computed(() => buildPracticeHint(question.value))

const answerItems = computed(() => [
  {
    value: 'answer',
    title: openAnswerPanels.value.includes('answer')
      ? '收起参考答案与解析（按 Space 快捷切换）'
      : '点击展开参考答案与解析（默认折叠防剧透 · 按 Space 切换）',
    content: question.value?.answer || '本题暂未录入参考答案。',
  },
])

const toolbarOptions = computed(() => [
  { value: 'prev', label: '上一题', disabled: !prevQuestion.value },
  { value: 'favorite', label: isFavorite.value ? '已收藏' : '收藏' },
  { value: 'mistake', label: isMistake.value ? '已入错题' : '错题本' },
  { value: 'sheet', label: '笔记 / AI提示' },
  { value: 'next', label: '下一题', disabled: !nextQuestion.value },
])

const formattedTimer = computed(() => {
  const m = String(Math.floor(remainingSeconds.value / 60)).padStart(2, '0')
  const s = String(remainingSeconds.value % 60).padStart(2, '0')
  return `${m}:${s}`
})

function toggleTimer() {
  if (timerRunning.value) {
    if (pomodoroInterval) window.clearInterval(pomodoroInterval)
    pomodoroInterval = undefined
    timerRunning.value = false
    return
  }
  timerRunning.value = true
  pomodoroInterval = window.setInterval(() => {
    if (remainingSeconds.value <= 1) {
      if (pomodoroInterval) window.clearInterval(pomodoroInterval)
      pomodoroInterval = undefined
      timerRunning.value = false
      remainingSeconds.value = pomodoroMinutes.value * 60
      toast({
        title: '专注番茄钟已完成',
        description: '干得漂亮！休息 5 分钟再继续下一轮刷题。',
        type: 'success',
      })
      return
    }
    remainingSeconds.value -= 1
  }, 1000)
}

function resetTimer() {
  if (pomodoroInterval) window.clearInterval(pomodoroInterval)
  pomodoroInterval = undefined
  timerRunning.value = false
  remainingSeconds.value = pomodoroMinutes.value * 60
}

function goQuestion(target: Question | null | undefined) {
  if (!target) return
  void router.push({
    path: `/practice/question/${target.id}`,
    query: bankId.value ? { bankId: String(bankId.value) } : undefined,
  })
}

async function handleToolbarSelect(action: string) {
  if (action === 'prev') goQuestion(prevQuestion.value)
  else if (action === 'next') goQuestion(nextQuestion.value)
  else if (action === 'favorite') {
    try {
      const next = await practice.toggleFavorite(questionId.value)
      toast({ title: next ? '已加入云端收藏夹' : '已取消收藏', type: 'default' })
    } catch (error) {
      toast({
        title: '收藏操作失败',
        description: error instanceof ApiError ? error.message : '请稍后重试',
        type: 'error',
      })
    }
  } else if (action === 'mistake') {
    try {
      const next = await practice.toggleMistake(questionId.value)
      toast({ title: next ? '已收录进专属错题本' : '已移出错题本', type: 'default' })
    } catch (error) {
      toast({
        title: '错题本操作失败',
        description: error instanceof ApiError ? error.message : '请稍后重试',
        type: 'error',
      })
    }
  } else if (action === 'sheet') {
    sheetOpen.value = true
  }
}

async function selectMastery(level: PracticeMasteryCode) {
  try {
    const next = await practice.setMastery(questionId.value, level)
    const labelMap: Record<PracticeMasteryCode, string> = {
      MASTERED: '已标记为「已掌握」',
      FUZZY: '已标记为「有点模糊」',
      REVIEW: '已标记为「待强化」',
      UNSEEN: '已重置掌握度状态',
    }
    toast({ title: labelMap[next], description: '已实时同步至云端刷题进度', type: 'success' })
  } catch (error) {
    toast({
      title: '更新掌握度失败',
      description: error instanceof ApiError ? error.message : '请稍后重试',
      type: 'error',
    })
  }
}

async function saveNote() {
  if (savingNote.value) return
  savingNote.value = true
  try {
    await practice.saveNote(questionId.value, draftNote.value)
    toast({ title: '个人刷题笔记已同步保存', type: 'success' })
  } catch (error) {
    toast({
      title: '保存笔记失败',
      description: error instanceof ApiError ? error.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    savingNote.value = false
  }
}

function handleKeydown(event: KeyboardEvent) {
  const tag = (event.target as HTMLElement | null)?.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA' || (event.target as HTMLElement | null)?.isContentEditable) {
    return
  }
  if (event.key === 'ArrowLeft' && prevQuestion.value) {
    event.preventDefault()
    goQuestion(prevQuestion.value)
  } else if (event.key === 'ArrowRight' && nextQuestion.value) {
    event.preventDefault()
    goQuestion(nextQuestion.value)
  } else if (event.code === 'Space') {
    event.preventDefault()
    openAnswerPanels.value = openAnswerPanels.value.includes('answer') ? [] : ['answer']
  }
}

async function loadQuestion() {
  loading.value = true
  locked40301.value = false
  notFound.value = false
  openAnswerPanels.value = []
  draftNote.value = practice.notesByQuestion[questionId.value] ?? ''

  try {
    question.value = await getQuestion(questionId.value)
    const detail = await practice.loadQuestionDetail(questionId.value).catch(() => null)
    if (detail) {
      draftNote.value = detail.noteContent ?? ''
    }
    if (bankId.value && !siblings.value.length) {
      const page = await listBankQuestions(bankId.value, 1, 100).catch(() => ({ records: [] }))
      siblings.value = (page.records ?? []).filter((item) => item.accessible !== false)
    }
  } catch (error) {
    if (error instanceof ApiError) {
      if (error.isMemberLocked) locked40301.value = true
      else if (error.status === 404 || error.code === 40400) notFound.value = true
      else toast({ title: '加载题目失败', description: error.message, type: 'error' })
    }
  } finally {
    loading.value = false
  }
}

watch(pomodoroMinutes, (mins) => {
  if (!timerRunning.value) remainingSeconds.value = mins * 60
})

watch(questionId, () => {
  void loadQuestion()
})

onMounted(() => {
  void loadQuestion()
  window.addEventListener('keydown', handleKeydown)
})

onUnmounted(() => {
  if (pomodoroInterval) window.clearInterval(pomodoroInterval)
  window.removeEventListener('keydown', handleKeydown)
})
</script>

<template>
  <div class="mx-auto max-w-4xl space-y-5 pb-10">
    <!-- 顶部沉浸刷题控制条 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="flex items-center gap-2">
        <button
          type="button"
          class="is-nav-pill"
          @click="router.push(bankId ? `/banks/${bankId}` : '/banks')"
        >
          <ArrowLeft :size="14" aria-hidden="true" />
          <span>返回题库</span>
        </button>
        <span
          v-if="siblings.length && currentIndex >= 0"
          class="rounded-full border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] px-3 py-1 text-xs font-semibold tabular-nums"
        >
          第 {{ currentIndex + 1 }} / {{ siblings.length }} 题
        </span>
      </div>

      <!-- E6 番茄专注计时器胶囊 -->
      <div class="flex items-center gap-1.5">
        <span class="is-nav-pill font-mono tabular-nums" data-testid="pomodoro-display">
          <Clock :size="13" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          {{ formattedTimer }}
        </span>
        <button type="button" class="is-nav-pill" :aria-label="timerRunning ? '暂停专注钟' : '启动专注钟'" @click="toggleTimer">
          <Pause v-if="timerRunning" :size="13" aria-hidden="true" />
          <Play v-else :size="13" aria-hidden="true" />
        </button>
        <button type="button" class="is-nav-pill" aria-label="重置专注钟" @click="resetTimer">
          <RotateCcw :size="13" aria-hidden="true" />
        </button>
      </div>
    </div>

    <!-- 40301 会员专享锁定 -->
    <div v-if="locked40301" class="py-10" data-testid="practice-vip-locked">
      <EmptyStateCard
        locked
        badge="VIP 专享题目 · 40301"
        title="该题目为会员专享内容"
        description="开通面试会员即可查看完整题干、高质量参考解析并参与 AI 模拟面试。"
        action-label="前往会员中心解锁"
        @action="router.push('/membership')"
      />
    </div>

    <!-- 404 不存在 -->
    <div v-else-if="notFound" class="py-10">
      <EmptyStateCard
        title="未找到该题目或无访问权限"
        description="该题目可能已被作者删除，或属于其他用户的私有题目。"
        action-label="返回题库广场"
        @action="router.push('/banks')"
      />
    </div>

    <!-- 主阅读与答题区 -->
    <template v-else>
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-5 rounded-3xl p-5 sm:p-7"
      >
        <div class="space-y-3">
          <div class="flex flex-wrap items-center gap-2">
            <span class="rounded-full bg-[color-mix(in_srgb,var(--is-accent-primary)_14%,transparent)] px-2.5 py-0.5 text-xs font-semibold text-[var(--is-accent-primary)]">
              {{ question?.questionType || 'BASIC' }}
            </span>
            <span class="rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_8%,transparent)] px-2.5 py-0.5 text-xs font-semibold">
              {{ question?.difficulty || 'MEDIUM' }}
            </span>
            <GlassBadge
              v-if="question?.memberOnly"
              text="VIP 专享"
              :speed="0.25"
              class="bg-amber-600 text-white"
            />
          </div>

          <h1 class="m-0 font-display text-2xl font-extrabold leading-snug" data-testid="practice-question-title">
            {{ question?.title || (loading ? '正在加载题目…' : '题目详情') }}
          </h1>

          <div v-if="(question?.tagList ?? question?.tags ?? []).length" class="flex flex-wrap gap-1.5">
            <span
              v-for="tag in question?.tagList ?? question?.tags ?? []"
              :key="tag"
              class="rounded-full border border-[var(--is-border-subtle)] px-2.5 py-0.5 text-xs text-[var(--is-text-secondary)]"
            >
              #{{ tag }}
            </span>
          </div>
        </div>

        <!-- 高对比纸感题干区 -->
        <div class="is-paper-reading p-5">
          <MarkdownViewer
            :content="question?.content"
            :empty-text="loading ? '加载题干中…' : '暂无题干描述'"
          />
        </div>

        <!-- 防剧透参考答案手风琴 -->
        <GlassAccordion
          v-model="openAnswerPanels"
          :items="answerItems"
          variant="tiles"
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          data-testid="answer-accordion"
        >
          <template #answer>
            <div class="is-paper-reading mt-2 p-4">
              <MarkdownViewer
                :content="question?.answer"
                empty-text="本题暂无参考答案（平台遵循真实原则，不自动伪造参考答案）。"
              />
            </div>
          </template>
        </GlassAccordion>

        <!-- 掌握度自评条（云端同步） -->
        <div class="flex flex-col justify-between gap-3 border-t border-[var(--is-border-subtle)] pt-4 sm:flex-row sm:items-center">
          <div class="flex flex-wrap items-center gap-2">
            <span class="text-xs font-semibold text-[var(--is-text-secondary)]">掌握度自评：</span>
            <button
              v-for="opt in [
                { value: 'MASTERED', testId: 'mastered', label: '✓ 已掌握' },
                { value: 'FUZZY', testId: 'fuzzy', label: '≈ 有点模糊' },
                { value: 'REVIEW', testId: 'review', label: '! 待强化' },
              ] as const"
              :key="opt.value"
              type="button"
              class="is-nav-pill"
              :class="{ 'is-nav-pill--primary': currentMastery === opt.value }"
              :data-testid="`mastery-${opt.testId}`"
              @click="selectMastery(opt.value)"
            >
              {{ opt.label }}
            </button>
          </div>

          <span class="text-[11px] text-[var(--is-text-muted)]">
            快捷键：←/→ 切题 · Space 显隐答案
          </span>
        </div>
      </GlassCard>

      <!-- 底部玻璃操作工具栏 -->
      <div class="flex justify-center">
        <GlassButtonGroup
          label="刷题操作工具栏"
          :options="toolbarOptions"
          size="md"
          :tint="appearance.barTint"
          data-testid="practice-toolbar"
          @select="handleToolbarSelect"
        >
          <template #icon="{ option }">
            <ChevronLeft v-if="option.value === 'prev'" :size="15" aria-hidden="true" />
            <Heart
              v-else-if="option.value === 'favorite'"
              :size="15"
              :class="isFavorite ? 'fill-rose-500 text-rose-500' : ''"
              aria-hidden="true"
            />
            <AlertCircle
              v-else-if="option.value === 'mistake'"
              :size="15"
              :class="isMistake ? 'text-amber-500' : ''"
              aria-hidden="true"
            />
            <Lightbulb v-else-if="option.value === 'sheet'" :size="15" aria-hidden="true" />
            <ChevronRight v-else :size="15" aria-hidden="true" />
          </template>
        </GlassButtonGroup>
      </div>
    </template>

    <!-- 底部拖拽抽屉：E3 AI 思路提示 + E1 个人笔记 + E6 番茄钟配置 -->
    <GlassSheet
      v-model="sheetOpen"
      v-model:snap="sheetSnap"
      title="刷题辅助抽屉"
      description="支持自由拖拽调整高度：查看答题框架、记录个人 Markdown 笔记或调整专注时长。"
      :snap-points="[0.45, 0.78]"
      close-label="关闭抽屉"
      handle-label="拖动调整抽屉高度"
      :tint="appearance.dialogTint"
      :blur="appearance.dialogBlur"
      :optics="appearance.dialogOptics"
    >
      <div class="space-y-4 pb-4">
        <GlassTabs
          v-model="sheetTab"
          :options="[
            { value: 'hint', label: 'AI 思路与追问（预览）' },
            { value: 'note', label: '我的刷题笔记' },
            { value: 'timer', label: '专注钟设置' },
          ]"
          label="辅助抽屉分类"
          size="sm"
        />

        <!-- E3 AI 思路提示模板 -->
        <div v-if="sheetTab === 'hint'" class="space-y-4">
          <div class="flex items-center justify-between gap-2">
            <div class="flex items-center gap-2 font-semibold">
              <Lightbulb :size="16" class="text-amber-500" aria-hidden="true" />
              <span>{{ hintGuide.frameworkTitle }}</span>
            </div>
            <span
              class="inline-flex items-center rounded-full bg-amber-500/15 px-2.5 py-0.5 text-[11px] font-semibold text-amber-700 dark:text-amber-300"
            >
              预览模板
            </span>
          </div>

          <div class="is-paper-reading space-y-2 p-4 text-sm">
            <div class="font-semibold text-[var(--is-accent-primary)]">建议答题步骤</div>
            <ol class="m-0 space-y-1.5 pl-5 text-xs leading-relaxed text-[var(--is-text-secondary)]">
              <li v-for="(step, idx) in hintGuide.steps" :key="idx">{{ step }}</li>
            </ol>
          </div>

          <div class="is-paper-reading space-y-2 p-4 text-sm">
            <div class="font-semibold text-[var(--is-accent-teal)]">面试官高频追问预演</div>
            <ul class="m-0 space-y-1.5 pl-5 text-xs leading-relaxed text-[var(--is-text-secondary)]">
              <li v-for="(fu, idx) in hintGuide.followUps" :key="idx">{{ fu }}</li>
            </ul>
          </div>

          <div class="is-paper-reading space-y-2 p-4 text-sm">
            <div class="font-semibold text-[var(--is-accent-coral)]">常见失分点避坑</div>
            <ul class="m-0 space-y-1.5 pl-5 text-xs leading-relaxed text-[var(--is-text-secondary)]">
              <li v-for="(pit, idx) in hintGuide.pitfalls" :key="idx">{{ pit }}</li>
            </ul>
          </div>
        </div>

        <!-- 云端个人笔记 -->
        <div v-else-if="sheetTab === 'note'" class="space-y-3">
          <div class="flex items-center justify-between">
            <span class="inline-flex items-center gap-1.5 text-xs font-semibold">
              <NotebookPen :size="14" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
              支持 Markdown，自动绑定当前题目云端保存
            </span>
            <button type="button" class="is-nav-pill" @click="notePreview = !notePreview">
              <BookOpen :size="13" aria-hidden="true" />
              <span>{{ notePreview ? '返回编辑' : '预览渲染' }}</span>
            </button>
          </div>

          <div v-if="notePreview" class="is-paper-reading min-h-40 p-4">
            <MarkdownViewer :content="draftNote" empty-text="还没有写下笔记内容。" />
          </div>
          <textarea
            v-else
            v-model="draftNote"
            rows="7"
            placeholder="记录你的口述提纲、踩坑记录或项目结合案例…"
            class="w-full rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5 text-sm text-[var(--is-text-primary)] outline-none focus:border-[var(--is-accent-primary)]"
            data-testid="practice-note-textarea"
          />

          <div class="flex justify-end">
            <GlassButton
              size="sm"
              material="tinted"
              :disabled="savingNote"
              class="bg-[var(--is-accent-primary)] text-white"
              data-testid="save-note-btn"
              @click="saveNote"
            >
              {{ savingNote ? '正在保存…' : '保存笔记' }}
            </GlassButton>
          </div>
        </div>

        <!-- E6 番茄钟时长滑杆 -->
        <div v-else class="space-y-4 py-2">
          <GlassSlider
            v-model="pomodoroMinutes"
            label="单轮专注时长（分钟）"
            :min="5"
            :max="60"
            :step="5"
            show-value
            :theme="appearance.theme"
          />
          <p class="m-0 text-xs text-[var(--is-text-muted)]">
            调整后将在暂停或重置状态自动生效，帮助你保持高强度模拟答题专注力。
          </p>
        </div>
      </div>
    </GlassSheet>
  </div>
</template>
