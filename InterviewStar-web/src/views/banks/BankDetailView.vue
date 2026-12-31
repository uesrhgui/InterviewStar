<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  GlassBadge,
  GlassButton,
  GlassCard,
  GlassInput,
  GlassSelect,
  GlassSwitch,
  toast,
} from '@thegw/liquidglass-vue'
import {
  ArrowLeft,
  Crown,
  FileUp,
  Heart,
  Lock,
  Pencil,
  Play,
  Plus,
  Search,
  Shuffle,
  Trash2,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import AppDialog from '@/components/common/AppDialog.vue'
import {
  createQuestion,
  deleteQuestion,
  getBank,
  listBankQuestions,
  updateQuestion,
} from '@/api/questions'
import type {
  Question,
  QuestionBank,
  QuestionDifficulty,
  QuestionType,
} from '@/api/types'
import EmptyStateCard from '@/components/common/EmptyStateCard.vue'
import ImportWizardDialog from './components/ImportWizardDialog.vue'
import { useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'
import { usePracticeStore } from '@/stores/practice'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const appearance = useAppearanceStore()
const practice = usePracticeStore()

const bankId = computed(() => Number(route.params.id))
const loading = ref(true)
const bank = ref<QuestionBank | null>(null)
const questions = ref<Question[]>([])
const totalQuestions = ref(0)
const locked40301 = ref(false)
const notFound = ref(false)

// 筛选条件
const keyword = ref('')
const difficultyFilter = ref<string | null>('ALL')
const typeFilter = ref<string | null>('ALL')
const masteryFilter = ref<string | null>('ALL')

// 导入与新建/编辑题目弹窗
const importDialogOpen = ref(false)
const questionDialogOpen = ref(false)
const editingQuestionId = ref<number | null>(null)
const qTitle = ref('')
const qContent = ref('')
const qAnswer = ref('')
const qDifficulty = ref<string | null>('MEDIUM')
const qType = ref<string | null>('BASIC')
const qTagsText = ref('')
const qMemberOnly = ref(false)
const savingQuestion = ref(false)

const difficultyOptions = [
  { value: 'ALL', label: '全部难度' },
  { value: 'EASY', label: '简单' },
  { value: 'MEDIUM', label: '中等' },
  { value: 'HARD', label: '困难' },
]

const typeOptions = [
  { value: 'ALL', label: '全部题型' },
  { value: 'BASIC', label: '基础原理' },
  { value: 'EXPERIENCE', label: '项目实战' },
  { value: 'DESIGN', label: '系统设计' },
  { value: 'ALGORITHM', label: '算法编码' },
]

const masteryOptions = [
  { value: 'ALL', label: '全部进度' },
  { value: 'UNSEEN', label: '未刷过' },
  { value: 'MASTERED', label: '已掌握' },
  { value: 'FUZZY', label: '有点模糊' },
  { value: 'REVIEW', label: '待强化' },
  { value: 'FAVORITE', label: '已收藏' },
  { value: 'MISTAKE', label: '错题本' },
  { value: 'NOTE', label: '有个人笔记' },
]

const canManage = computed(() => {
  if (!bank.value) return false
  if (bank.value.ownerType === 'SYSTEM') return auth.isAdmin
  return auth.isAdmin || bank.value.ownerId === auth.user?.id
})

const filteredQuestions = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return questions.value.filter((q) => {
    if (kw) {
      const tags = (q.tagList ?? q.tags ?? []).join(' ').toLowerCase()
      const hit = q.title.toLowerCase().includes(kw) || tags.includes(kw)
      if (!hit) return false
    }
    if (difficultyFilter.value && difficultyFilter.value !== 'ALL' && q.difficulty !== difficultyFilter.value) {
      return false
    }
    if (typeFilter.value && typeFilter.value !== 'ALL' && q.questionType !== typeFilter.value) {
      return false
    }
    const m = practice.masteryOf(q.id)
    if (masteryFilter.value === 'UNSEEN' && m !== 'UNSEEN') return false
    if (masteryFilter.value === 'MASTERED' && m !== 'MASTERED') return false
    if (masteryFilter.value === 'FUZZY' && m !== 'FUZZY') return false
    if (masteryFilter.value === 'REVIEW' && m !== 'REVIEW') return false
    if (masteryFilter.value === 'FAVORITE' && !practice.isFavorited(q.id)) return false
    if (masteryFilter.value === 'MISTAKE' && !practice.isMistake(q.id)) return false
    if (masteryFilter.value === 'NOTE' && !practice.hasNote(q.id)) return false
    return true
  })
})

const masteredInBank = computed(
  () => questions.value.filter((q) => practice.masteryOf(q.id) === 'MASTERED').length,
)

const masteryPercent = computed(() => {
  if (!questions.value.length) return 0
  return Math.round((masteredInBank.value / questions.value.length) * 100)
})

function difficultyLabel(val: string): string {
  return { EASY: '简单', MEDIUM: '中等', HARD: '困难' }[val] ?? val
}

function typeLabel(val: string): string {
  return { BASIC: '基础', EXPERIENCE: '实战', DESIGN: '设计', ALGORITHM: '算法' }[val] ?? val
}

function masteryBadge(questionId: number): { text: string; cls: string } | null {
  const level = practice.masteryOf(questionId)
  if (level === 'MASTERED') {
    return { text: '已掌握', cls: 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300' }
  }
  if (level === 'FUZZY') {
    return { text: '模糊', cls: 'bg-amber-500/15 text-amber-700 dark:text-amber-300' }
  }
  if (level === 'REVIEW') {
    return { text: '待强化', cls: 'bg-rose-500/15 text-rose-700 dark:text-rose-300' }
  }
  return null
}

async function handleToggleFavorite(questionId: number) {
  try {
    await practice.toggleFavorite(questionId)
  } catch (error) {
    toast({
      title: '更新收藏状态失败',
      description: error instanceof ApiError ? error.message : '请稍后重试',
      type: 'error',
    })
  }
}

async function loadDetail() {
  if (!Number.isFinite(bankId.value) || bankId.value <= 0) {
    notFound.value = true
    loading.value = false
    return
  }
  loading.value = true
  locked40301.value = false
  notFound.value = false

  try {
    const [bankInfo, qPage] = await Promise.all([
      getBank(bankId.value),
      listBankQuestions(bankId.value, 1, 100),
    ])
    bank.value = bankInfo
    questions.value = qPage.records ?? []
    totalQuestions.value = qPage.total ?? questions.value.length
    if (questions.value.length) {
      await practice.loadBatchStates(questions.value.map((q) => q.id)).catch(() => {
        // 离线或批量状态未就绪时不影响题库题单浏览
      })
    }
  } catch (error) {
    if (error instanceof ApiError) {
      if (error.isMemberLocked) {
        locked40301.value = true
      } else if (error.status === 404 || error.code === 40400) {
        notFound.value = true
      } else {
        toast({ title: '加载题库失败', description: error.message, type: 'error' })
      }
    }
  } finally {
    loading.value = false
  }
}

function startPractice(random = false) {
  const pool = filteredQuestions.value.filter((q) => q.accessible !== false)
  if (!pool.length) {
    toast({ title: '当前筛选下没有可刷题目', type: 'warning' })
    return
  }
  const chosen = random ? pool[Math.floor(Math.random() * pool.length)]! : pool[0]!
  void router.push({
    path: `/practice/question/${chosen.id}`,
    query: { bankId: String(bankId.value), mode: random ? 'random' : 'seq' },
  })
}

function openCreateQuestion() {
  editingQuestionId.value = null
  qTitle.value = ''
  qContent.value = ''
  qAnswer.value = ''
  qDifficulty.value = 'MEDIUM'
  qType.value = 'BASIC'
  qTagsText.value = ''
  qMemberOnly.value = false
  questionDialogOpen.value = true
}

function openEditQuestion(q: Question) {
  editingQuestionId.value = q.id
  qTitle.value = q.title
  qContent.value = q.content ?? ''
  qAnswer.value = q.answer ?? ''
  qDifficulty.value = q.difficulty
  qType.value = q.questionType
  qTagsText.value = (q.tagList ?? q.tags ?? []).join(', ')
  qMemberOnly.value = Boolean(q.memberOnly)
  questionDialogOpen.value = true
}

async function handleSaveQuestion() {
  if (!qTitle.value.trim() || !qContent.value.trim()) {
    toast({ title: '请填写题目标题与题干内容', type: 'warning' })
    return
  }
  const tags = qTagsText.value
    .split(/[,，\s]+/)
    .map((item) => item.trim())
    .filter(Boolean)

  const payload = {
    title: qTitle.value.trim(),
    content: qContent.value.trim(),
    answer: qAnswer.value.trim() || undefined,
    difficulty: (qDifficulty.value || 'MEDIUM') as QuestionDifficulty,
    questionType: (qType.value || 'BASIC') as QuestionType,
    tags,
    tagList: tags,
    memberOnly: bank.value?.ownerType === 'SYSTEM' ? qMemberOnly.value : false,
  }

  savingQuestion.value = true
  try {
    if (editingQuestionId.value) {
      await updateQuestion(editingQuestionId.value, payload)
      toast({ title: '题目更新成功', type: 'success' })
    } else {
      await createQuestion(bankId.value, payload, bank.value?.ownerType === 'SYSTEM')
      toast({ title: '题目创建成功并已关联题库', type: 'success' })
    }
    questionDialogOpen.value = false
    await loadDetail()
  } catch (error) {
    toast({
      title: '保存题目失败',
      description: error instanceof ApiError ? error.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    savingQuestion.value = false
  }
}

async function handleDeleteQuestion(q: Question) {
  try {
    await deleteQuestion(q.id)
    questions.value = questions.value.filter((item) => item.id !== q.id)
    totalQuestions.value = Math.max(0, totalQuestions.value - 1)
    toast({ title: `已删除题目「${q.title}」`, type: 'success' })
  } catch (error) {
    toast({
      title: '删除题目失败',
      description: error instanceof ApiError ? error.message : '请稍后重试',
      type: 'error',
    })
  }
}

watch(bankId, () => {
  void loadDetail()
})

onMounted(() => {
  void loadDetail()
})
</script>

<template>
  <div class="space-y-6">
    <!-- 会员专享 40301 锁定态 -->
    <div v-if="locked40301" class="py-10" data-testid="bank-vip-locked">
      <EmptyStateCard
        locked
        badge="VIP 专享题库 · 40301"
        title="该官方题库仅对面试会员开放"
        description="开通面试会员即可解锁全部官方专享题库、深度解析与每月 3 次全流程 AI 模拟面试。"
        action-label="前往会员中心解锁"
        @action="router.push('/membership')"
      />
    </div>

    <!-- 404 不存在或他人私有 -->
    <div v-else-if="notFound" class="py-10" data-testid="bank-not-found">
      <EmptyStateCard
        title="未找到该题库或无访问权限"
        description="该题库可能已被删除，或属于其他用户的私有题库。"
        action-label="返回题库广场"
        @action="router.push('/banks')"
      />
    </div>

    <!-- 正常详情视图 -->
    <template v-else>
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-5 rounded-3xl p-5 sm:p-6"
      >
        <div class="flex flex-wrap items-center justify-between gap-3">
          <button
            type="button"
            class="is-nav-pill"
            @click="router.push(bank?.ownerType === 'USER' ? '/my/banks' : '/banks')"
          >
            <ArrowLeft :size="14" aria-hidden="true" />
            <span>返回题库列表</span>
          </button>

          <div class="flex flex-wrap items-center gap-2">
            <GlassBadge
              :text="bank?.ownerType === 'SYSTEM' ? '官方题库' : '私人题库'"
              :speed="0.25"
              class="bg-[var(--is-accent-primary)] text-white"
            />
            <GlassBadge
              v-if="bank?.memberOnly"
              text="VIP 专享"
              :speed="0.25"
              class="bg-amber-600 text-white"
            />
          </div>
        </div>

        <div class="flex flex-col justify-between gap-5 lg:flex-row lg:items-end">
          <div class="space-y-2">
            <h1 class="m-0 font-display text-2xl font-extrabold sm:text-3xl" data-testid="bank-detail-title">
              {{ bank?.title || (loading ? '加载题库中…' : '题库详情') }}
            </h1>
            <p class="m-0 max-w-2xl text-sm text-[var(--is-text-secondary)]">
              {{ bank?.description || '支持顺序刷题、随机抽题、云端掌握度追踪与 AI 面试定向出题。' }}
            </p>
            <div class="flex flex-wrap items-center gap-3 pt-1 text-xs text-[var(--is-text-muted)]">
              <span>共 <strong class="text-[var(--is-text-primary)] tabular-nums">{{ totalQuestions }}</strong> 道题目</span>
              <span>·</span>
              <span>已掌握 <strong class="text-[var(--is-accent-teal)] tabular-nums">{{ masteredInBank }}</strong> 题（{{ masteryPercent }}%）</span>
            </div>
          </div>

          <div class="flex flex-wrap items-center gap-2.5">
            <GlassButton
              size="md"
              material="tinted"
              icon-position="start"
              class="bg-[var(--is-accent-primary)] text-white"
              data-testid="start-seq-practice-btn"
              @click="startPractice(false)"
            >
              <template #icon><Play :size="15" aria-hidden="true" /></template>
              开始顺序刷题
            </GlassButton>
            <GlassButton size="md" icon-position="start" @click="startPractice(true)">
              <template #icon><Shuffle :size="15" aria-hidden="true" /></template>
              随机抽题
            </GlassButton>
            <GlassButton v-if="canManage" size="md" icon-position="start" data-testid="open-create-question-btn" @click="openCreateQuestion">
              <template #icon><Plus :size="15" aria-hidden="true" /></template>
              新建题目
            </GlassButton>
            <GlassButton v-if="canManage" size="md" icon-position="start" data-testid="open-import-wizard-btn" @click="importDialogOpen = true">
              <template #icon><FileUp :size="15" aria-hidden="true" /></template>
              AI 导入文档
            </GlassButton>
          </div>
        </div>

        <!-- E1 本地掌握进度条 -->
        <div class="h-2 overflow-hidden rounded-full bg-[var(--is-border-subtle)]">
          <div
            class="h-full rounded-full bg-gradient-to-r from-[var(--is-accent-primary)] to-[var(--is-accent-teal)] transition-all duration-300"
            :style="{ width: `${masteryPercent}%` }"
          />
        </div>
      </GlassCard>

      <!-- 筛选栏 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="grid gap-3 rounded-3xl p-4 sm:grid-cols-2 lg:grid-cols-[1.4fr_repeat(3,1fr)]"
      >
        <GlassInput
          v-model="keyword"
          type="search"
          placeholder="搜索题目标题或标签…"
          clearable
          clear-label="清空搜索"
          size="sm"
        >
          <template #start><Search :size="14" aria-hidden="true" /></template>
        </GlassInput>
        <GlassSelect v-model="difficultyFilter" label="按难度筛选" :options="difficultyOptions" compact />
        <GlassSelect v-model="typeFilter" label="按题型筛选" :options="typeOptions" compact />
        <GlassSelect v-model="masteryFilter" label="按掌握进度筛选" :options="masteryOptions" compact />
      </GlassCard>

      <!-- 题目列表 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-3 rounded-3xl p-5"
      >
        <div v-if="filteredQuestions.length" class="space-y-2.5" data-testid="bank-questions-list">
          <div
            v-for="(q, idx) in filteredQuestions"
            :key="q.id"
            class="flex flex-col justify-between gap-3 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-4 sm:flex-row sm:items-center"
          >
            <button
              type="button"
              class="min-w-0 flex-1 cursor-pointer border-0 bg-transparent p-0 text-left text-inherit"
              @click="
                q.accessible === false
                  ? router.push('/membership')
                  : router.push({ path: `/practice/question/${q.id}`, query: { bankId: String(bankId) } })
              "
            >
              <div class="flex flex-wrap items-center gap-2">
                <span class="font-mono text-xs text-[var(--is-text-muted)]">#{{ idx + 1 }}</span>
                <strong class="truncate text-sm font-bold">{{ q.title }}</strong>
                <span class="rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_7%,transparent)] px-2 py-0.5 text-[11px] font-medium">
                  {{ difficultyLabel(q.difficulty) }}
                </span>
                <span class="rounded-full bg-[color-mix(in_srgb,var(--is-accent-primary)_11%,transparent)] px-2 py-0.5 text-[11px] font-medium text-[var(--is-accent-primary)]">
                  {{ typeLabel(q.questionType) }}
                </span>
                <span
                  v-if="q.memberOnly"
                  class="inline-flex items-center gap-1 rounded-full bg-amber-500/15 px-2 py-0.5 text-[11px] font-semibold text-amber-700 dark:text-amber-300"
                >
                  <Lock v-if="q.accessible === false" :size="11" aria-hidden="true" />
                  <Crown v-else :size="11" aria-hidden="true" />
                  {{ q.accessible === false ? 'VIP 锁定' : 'VIP' }}
                </span>
                <span
                  v-if="masteryBadge(q.id)"
                  class="rounded-full px-2 py-0.5 text-[11px] font-semibold"
                  :class="masteryBadge(q.id)!.cls"
                >
                  {{ masteryBadge(q.id)!.text }}
                </span>
              </div>

              <div v-if="(q.tagList ?? q.tags ?? []).length" class="mt-1.5 flex flex-wrap gap-1.5">
                <span
                  v-for="tag in (q.tagList ?? q.tags ?? []).slice(0, 5)"
                  :key="tag"
                  class="text-[11px] text-[var(--is-text-muted)]"
                >
                  #{{ tag }}
                </span>
              </div>
            </button>

            <div class="flex shrink-0 items-center gap-1.5">
              <button
                type="button"
                class="is-nav-pill"
                :aria-pressed="practice.isFavorited(q.id)"
                aria-label="收藏题目"
                @click="handleToggleFavorite(q.id)"
              >
                <Heart
                  :size="13"
                  :class="practice.isFavorited(q.id) ? 'fill-rose-500 text-rose-500' : ''"
                  aria-hidden="true"
                />
              </button>

              <template v-if="canManage">
                <button type="button" class="is-nav-pill" aria-label="编辑题目" @click="openEditQuestion(q)">
                  <Pencil :size="13" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  class="is-nav-pill text-rose-600 dark:text-rose-400"
                  aria-label="删除题目"
                  @click="handleDeleteQuestion(q)"
                >
                  <Trash2 :size="13" aria-hidden="true" />
                </button>
              </template>

              <button
                type="button"
                class="is-nav-pill is-nav-pill--primary"
                @click="
                  q.accessible === false
                    ? router.push('/membership')
                    : router.push({ path: `/practice/question/${q.id}`, query: { bankId: String(bankId) } })
                "
              >
                {{ q.accessible === false ? '去解锁' : '去刷题' }}
              </button>
            </div>
          </div>
        </div>
        <p v-else class="m-0 py-10 text-center text-xs text-[var(--is-text-muted)]">
          {{ loading ? '正在加载题目列表…' : '当前题库或筛选条件下暂无题目。' }}
        </p>
      </GlassCard>
    </template>

    <!-- 新建/编辑题目弹窗 -->
    <AppDialog
      v-model="questionDialogOpen"
      size="lg"
      :title="editingQuestionId ? '编辑题目' : '新建题目'"
      description="支持 Markdown 与代码块格式；参考答案可留空，系统不会伪造参考答案。"
      confirm-label="关闭"
    >
      <div class="max-h-[65vh] space-y-3.5 overflow-x-hidden overflow-y-auto px-1 py-2">
        <GlassInput v-model="qTitle" label="题目标题" placeholder="例如：Redis 缓存穿透、击穿与雪崩的区别与治理方案" required data-testid="question-title-input" />

        <div class="grid gap-3 sm:grid-cols-2">
          <GlassSelect
            v-model="qDifficulty"
            label="难度"
            :options="difficultyOptions.filter((o) => o.value !== 'ALL')"
          />
          <GlassSelect
            v-model="qType"
            label="题型"
            :options="typeOptions.filter((o) => o.value !== 'ALL')"
          />
        </div>

        <GlassInput v-model="qTagsText" label="标签（逗号分隔）" placeholder="Redis, 高并发, 缓存架构" clearable />

        <label class="block space-y-1.5 text-xs font-semibold text-[var(--is-text-secondary)]">
          <span>题目正文（支持 Markdown）</span>
          <textarea
            v-model="qContent"
            rows="4"
            placeholder="请输入完整题目描述与考察背景…"
            class="w-full rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3 text-sm text-[var(--is-text-primary)] outline-none focus:border-[var(--is-accent-primary)]"
            data-testid="question-content-input"
          />
        </label>

        <label class="block space-y-1.5 text-xs font-semibold text-[var(--is-text-secondary)]">
          <span>参考答案（可选，支持 Markdown）</span>
          <textarea
            v-model="qAnswer"
            rows="4"
            placeholder="选填；如暂不确定可留空"
            class="w-full rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3 text-sm text-[var(--is-text-primary)] outline-none focus:border-[var(--is-accent-primary)]"
          />
        </label>

        <GlassSwitch
          v-if="bank?.ownerType === 'SYSTEM' && auth.isAdmin"
          v-model="qMemberOnly"
          label="设为会员专享题目"
          description="非会员在免费题库列表中仅可见标题摘要，无法查看正文与答案"
          size="sm"
          :theme="appearance.theme"
        />
      </div>

      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" @click="questionDialogOpen = false">取消</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="savingQuestion"
            class="bg-[var(--is-accent-primary)] text-white"
            data-testid="confirm-save-question-btn"
            @click="handleSaveQuestion"
          >
            {{ savingQuestion ? '保存中…' : '保存题目' }}
          </GlassButton>
        </div>
      </template>
    </AppDialog>

    <!-- AI 导入文档弹窗 -->
    <ImportWizardDialog
      v-if="bank"
      v-model="importDialogOpen"
      :bank-id="bank.id"
      :bank-title="bank.title"
      @completed="loadDetail"
    />
  </div>
</template>
