<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  GlassButton,
  GlassCard,
  GlassCheckbox,
  GlassDialog,
  GlassInput,
  GlassSelect,
  GlassSwitch,
  toast,
} from '@thegw/liquidglass-vue'
import {
  BookOpenCheck,
  Edit3,
  FilePlus2,
  FileUp,
  FolderPlus,
  Lock,
  Search,
  Trash2,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import {
  batchDeleteQuestions,
  createBank,
  createQuestion,
  deleteBank,
  deleteQuestion,
  listBankQuestions,
  listBanks,
  updateBank,
  updateQuestion,
} from '@/api/questions'
import type {
  BankStatus,
  Question,
  QuestionBank,
  QuestionDifficulty,
  QuestionType,
} from '@/api/types'
import { useAppearanceStore } from '@/stores/appearance'
import ImportWizardDialog from '@/views/banks/components/ImportWizardDialog.vue'

const appearance = useAppearanceStore()

// 官方题库状态
const loadingBanks = ref(true)
const banks = ref<QuestionBank[]>([])
const bankKeyword = ref('')
const selectedBankId = ref<number | null>(null)

// 题库新增/编辑弹窗
const bankDialogOpen = ref(false)
const editingBankId = ref<number | null>(null)
const bankTitle = ref('')
const bankDescription = ref('')
const bankPicture = ref('')
const bankStatus = ref<string | null>('READY')
const bankMemberOnly = ref(false)
const savingBank = ref(false)

// 题库删除弹窗
const bankDeleteTarget = ref<QuestionBank | null>(null)
const bankDeleteDialogOpen = ref(false)
const deletingBank = ref(false)

// AI 导入向导
const importTargetBank = ref<QuestionBank | null>(null)
const importDialogOpen = ref(false)

// 选中题库下题目运营状态
const loadingQuestions = ref(false)
const questions = ref<Question[]>([])
const questionKeyword = ref('')
const selectedQuestionIds = ref<number[]>([])

// 题目新增/编辑弹窗
const questionDialogOpen = ref(false)
const editingQuestionId = ref<number | null>(null)
const qTitle = ref('')
const qContent = ref('')
const qAnswer = ref('')
const qType = ref<string | null>('BASIC')
const qDifficulty = ref<string | null>('MEDIUM')
const qTagsText = ref('')
const qMemberOnly = ref(false)
const savingQuestion = ref(false)

// 批量删除确认弹窗
const batchDeleteDialogOpen = ref(false)
const deletingQuestions = ref(false)

const bankStatusOptions = [
  { value: 'READY', label: 'READY · 已发布上架' },
  { value: 'DRAFT', label: 'DRAFT · 草稿筹备' },
  { value: 'DISABLED', label: 'DISABLED · 已下架停用' },
]

const questionTypeOptions = [
  { value: 'BASIC', label: 'BASIC · 基础原理' },
  { value: 'EXPERIENCE', label: 'EXPERIENCE · 项目实战' },
  { value: 'DESIGN', label: 'DESIGN · 系统架构设计' },
  { value: 'ALGORITHM', label: 'ALGORITHM · 算法与数据结构' },
]

const difficultyOptions = [
  { value: 'EASY', label: 'EASY · 简单' },
  { value: 'MEDIUM', label: 'MEDIUM · 中等' },
  { value: 'HARD', label: 'HARD · 困难' },
]

const selectedBank = computed<QuestionBank | null>(
  () => banks.value.find((b) => b.id === selectedBankId.value) ?? null,
)

const allQuestionsSelected = computed(
  () =>
    questions.value.length > 0 &&
    questions.value.every((q) => selectedQuestionIds.value.includes(q.id)),
)

async function fetchOfficialBanks() {
  loadingBanks.value = true
  try {
    const page = await listBanks('OFFICIAL', bankKeyword.value.trim(), 1, 50)
    banks.value = page.records ?? []
    if (banks.value.length > 0) {
      const stillExists = banks.value.some((b) => b.id === selectedBankId.value)
      if (!stillExists) {
        selectedBankId.value = banks.value[0]!.id
      }
      if (selectedBankId.value) {
        await fetchBankQuestions(selectedBankId.value)
      }
    } else {
      selectedBankId.value = null
      questions.value = []
    }
  } catch (err) {
    toast({
      title: '加载官方题库失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    loadingBanks.value = false
  }
}

async function fetchBankQuestions(bankId: number) {
  loadingQuestions.value = true
  selectedQuestionIds.value = []
  try {
    const page = await listBankQuestions(bankId, 1, 100, questionKeyword.value.trim())
    questions.value = page.records ?? []
  } catch (err) {
    toast({
      title: '加载题目列表失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    loadingQuestions.value = false
  }
}

function selectBank(bank: QuestionBank) {
  if (selectedBankId.value === bank.id) return
  selectedBankId.value = bank.id
  questionKeyword.value = ''
  void fetchBankQuestions(bank.id)
}

function openCreateBankModal() {
  editingBankId.value = null
  bankTitle.value = ''
  bankDescription.value = ''
  bankPicture.value = ''
  bankStatus.value = 'READY'
  bankMemberOnly.value = false
  bankDialogOpen.value = true
}

function openEditBankModal(bank: QuestionBank) {
  editingBankId.value = bank.id
  bankTitle.value = bank.title
  bankDescription.value = bank.description ?? ''
  bankPicture.value = bank.picture ?? ''
  bankStatus.value = bank.status || 'READY'
  bankMemberOnly.value = Boolean(bank.memberOnly)
  bankDialogOpen.value = true
}

async function handleSaveBank() {
  if (savingBank.value) return
  const title = bankTitle.value.trim()
  if (!title) {
    toast({ title: '请输入官方题库名称', type: 'error' })
    return
  }

  savingBank.value = true
  try {
    const status = (bankStatus.value as BankStatus) || 'READY'
    if (editingBankId.value) {
      await updateBank(editingBankId.value, {
        title,
        description: bankDescription.value.trim() || undefined,
        picture: bankPicture.value.trim() || undefined,
        status,
        memberOnly: bankMemberOnly.value,
      })
      toast({ title: '官方题库配置已更新', type: 'success' })
    } else {
      const createdId = await createBank(
        {
          title,
          description: bankDescription.value.trim() || undefined,
          picture: bankPicture.value.trim() || undefined,
          status,
          memberOnly: bankMemberOnly.value,
        },
        true,
      )
      selectedBankId.value = createdId
      toast({ title: '官方题库已创建', type: 'success' })
    }
    bankDialogOpen.value = false
    await fetchOfficialBanks()
  } catch (err) {
    toast({
      title: '保存官方题库失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    savingBank.value = false
  }
}

async function handleQuickToggleBankVip(bank: QuestionBank, nextVip: boolean) {
  try {
    await updateBank(bank.id, { memberOnly: nextVip })
    bank.memberOnly = nextVip
    toast({
      title: nextVip ? `已将「${bank.title}」设为 VIP 专享` : `已将「${bank.title}」设为免费公开`,
      type: 'success',
    })
  } catch (err) {
    toast({
      title: '切换 VIP 属性失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  }
}

function askDeleteBank(bank: QuestionBank) {
  bankDeleteTarget.value = bank
  bankDeleteDialogOpen.value = true
}

async function confirmDeleteBank() {
  const target = bankDeleteTarget.value
  if (!target || deletingBank.value) return
  deletingBank.value = true
  try {
    await deleteBank(target.id)
    bankDeleteDialogOpen.value = false
    bankDeleteTarget.value = null
    toast({ title: '官方题库已删除', type: 'success' })
    await fetchOfficialBanks()
  } catch (err) {
    toast({
      title: '删除官方题库失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    deletingBank.value = false
  }
}

function openImportModal(bank: QuestionBank) {
  importTargetBank.value = bank
  importDialogOpen.value = true
}

function handleImportCompleted() {
  if (selectedBankId.value) {
    void fetchBankQuestions(selectedBankId.value)
  }
}

// 题目 CRUD 与批量删除
function openCreateQuestionModal() {
  if (!selectedBankId.value) return
  editingQuestionId.value = null
  qTitle.value = ''
  qContent.value = ''
  qAnswer.value = ''
  qType.value = 'BASIC'
  qDifficulty.value = 'MEDIUM'
  qTagsText.value = ''
  qMemberOnly.value = Boolean(selectedBank.value?.memberOnly)
  questionDialogOpen.value = true
}

function openEditQuestionModal(q: Question) {
  editingQuestionId.value = q.id
  qTitle.value = q.title
  qContent.value = q.content ?? ''
  qAnswer.value = q.answer ?? ''
  qType.value = q.questionType || 'BASIC'
  qDifficulty.value = q.difficulty || 'MEDIUM'
  qTagsText.value = (q.tagList ?? q.tags ?? []).join(', ')
  qMemberOnly.value = Boolean(q.memberOnly)
  questionDialogOpen.value = true
}

async function handleSaveQuestion() {
  if (savingQuestion.value || !selectedBankId.value) return
  const title = qTitle.value.trim()
  const content = qContent.value.trim() || title
  if (!title) {
    toast({ title: '请输入题目标题', type: 'error' })
    return
  }

  const tags = qTagsText.value
    .split(/[,，]/)
    .map((s) => s.trim())
    .filter(Boolean)

  savingQuestion.value = true
  try {
    const payload = {
      title,
      content,
      answer: qAnswer.value.trim() || undefined,
      questionType: (qType.value as QuestionType) || 'BASIC',
      difficulty: (qDifficulty.value as QuestionDifficulty) || 'MEDIUM',
      tags,
      tagList: tags,
      memberOnly: qMemberOnly.value,
    }

    if (editingQuestionId.value) {
      await updateQuestion(editingQuestionId.value, payload)
      toast({ title: '官方题目已更新（已同步 Outbox 索引）', type: 'success' })
    } else {
      await createQuestion(selectedBankId.value, payload, true)
      toast({ title: '官方题目已发布入库', type: 'success' })
    }
    questionDialogOpen.value = false
    await fetchBankQuestions(selectedBankId.value)
  } catch (err) {
    toast({
      title: '保存题目失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    savingQuestion.value = false
  }
}

async function handleDeleteSingleQuestion(q: Question) {
  if (!selectedBankId.value) return
  try {
    await deleteQuestion(q.id)
    questions.value = questions.value.filter((item) => item.id !== q.id)
    selectedQuestionIds.value = selectedQuestionIds.value.filter((id) => id !== q.id)
    toast({ title: `已删除题目 #${q.id}`, type: 'success' })
  } catch (err) {
    toast({
      title: '删除题目失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  }
}

function toggleSelectQuestion(id: number, checked: boolean) {
  if (checked && !selectedQuestionIds.value.includes(id)) {
    selectedQuestionIds.value = [...selectedQuestionIds.value, id]
  } else if (!checked) {
    selectedQuestionIds.value = selectedQuestionIds.value.filter((item) => item !== id)
  }
}

function toggleSelectAllQuestions(checked: boolean) {
  if (checked) {
    selectedQuestionIds.value = questions.value.map((q) => q.id)
  } else {
    selectedQuestionIds.value = []
  }
}

async function confirmBatchDeleteQuestions() {
  if (!selectedQuestionIds.value.length || deletingQuestions.value || !selectedBankId.value) return
  deletingQuestions.value = true
  try {
    await batchDeleteQuestions(selectedQuestionIds.value)
    const count = selectedQuestionIds.value.length
    batchDeleteDialogOpen.value = false
    selectedQuestionIds.value = []
    toast({
      title: `已批量删除 ${count} 道官方题目`,
      type: 'success',
    })
    await fetchBankQuestions(selectedBankId.value)
  } catch (err) {
    toast({
      title: '批量删除失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    deletingQuestions.value = false
  }
}

onMounted(() => {
  void fetchOfficialBanks()
})
</script>

<template>
  <section class="space-y-5 pb-8" data-testid="admin-banks-view">
    <div class="grid gap-5 xl:grid-cols-[0.88fr_1.12fr]">
      <!-- 左栏：官方题库管理与 VIP 开关 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-4 rounded-3xl p-5 sm:p-6"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <BookOpenCheck :size="18" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
            <h2 class="m-0 font-display text-base font-bold">官方题库目录 ({{ banks.length }})</h2>
          </div>

          <GlassButton
            type="button"
            material="tinted"
            size="sm"
            class="bg-[var(--is-accent-primary)] text-white"
            data-testid="admin-create-bank-btn"
            @click="openCreateBankModal"
          >
            新建官方题库
            <template #icon><FolderPlus :size="14" aria-hidden="true" /></template>
          </GlassButton>
        </div>

        <div class="flex items-center gap-2">
          <div class="flex-1">
            <GlassInput
              v-model="bankKeyword"
              name="adminBankKeyword"
              placeholder="检索官方题库名称…"
              clearable
              size="sm"
              @keydown.enter="fetchOfficialBanks"
            >
              <template #start><Search :size="14" aria-hidden="true" /></template>
            </GlassInput>
          </div>
          <button type="button" class="is-nav-pill" @click="fetchOfficialBanks">检索</button>
        </div>

        <div v-if="loadingBanks" class="py-8 text-center text-xs text-[var(--is-text-muted)]">
          正在加载官方题库列表…
        </div>

        <div v-else-if="!banks.length" class="rounded-2xl border border-dashed border-[var(--is-border-subtle)] px-4 py-8 text-center text-xs text-[var(--is-text-muted)]">
          暂无官方题库，点击右上角「新建官方题库」开始建设平台知识资产。
        </div>

        <div v-else class="max-h-[560px] space-y-2.5 overflow-y-auto pr-1">
          <div
            v-for="bank in banks"
            :key="bank.id"
            class="cursor-pointer space-y-3 rounded-2xl border p-4 transition-colors"
            :class="
              selectedBankId === bank.id
                ? 'border-[var(--is-accent-primary)] bg-[color-mix(in_srgb,var(--is-accent-primary)_10%,var(--is-surface-paper))]'
                : 'border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] hover:border-[var(--is-accent-primary)]/40'
            "
            :data-testid="`admin-bank-card-${bank.id}`"
            @click="selectBank(bank)"
          >
            <div class="flex items-start justify-between gap-2">
              <div class="min-w-0">
                <div class="flex flex-wrap items-center gap-2">
                  <strong class="truncate text-sm text-[var(--is-text-primary)]">{{ bank.title }}</strong>
                  <span class="rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_8%,transparent)] px-2 py-0.5 font-mono text-[10px] font-semibold">
                    {{ bank.status || 'READY' }}
                  </span>
                  <span
                    v-if="bank.memberOnly"
                    class="inline-flex items-center gap-1 rounded-full bg-amber-500/16 px-2 py-0.5 text-[10px] font-bold text-amber-700 dark:text-amber-300"
                  >
                    <Lock :size="10" aria-hidden="true" />
                    <span>VIP</span>
                  </span>
                </div>
                <p class="m-0 mt-1 line-clamp-2 text-xs text-[var(--is-text-muted)]">
                  {{ bank.description || '官方标准题库 · 改动实时通过事务 Outbox 同步 RAG 索引' }}
                </p>
              </div>
            </div>

            <div
              class="flex flex-wrap items-center justify-between gap-2 border-t border-[var(--is-border-subtle)] pt-2.5"
              @click.stop
            >
              <GlassSwitch
                :model-value="Boolean(bank.memberOnly)"
                label="VIP 专享"
                size="sm"
                :theme="appearance.theme"
                @update:model-value="handleQuickToggleBankVip(bank, $event)"
              />

              <div class="flex items-center gap-1.5">
                <button
                  type="button"
                  class="is-nav-pill"
                  :data-testid="`admin-import-bank-${bank.id}`"
                  @click="openImportModal(bank)"
                >
                  <FileUp :size="12" class="text-[var(--is-accent-cyan)]" aria-hidden="true" />
                  <span>AI 导入</span>
                </button>
                <button
                  type="button"
                  class="is-nav-pill"
                  @click="openEditBankModal(bank)"
                >
                  <Edit3 :size="12" aria-hidden="true" />
                  <span>编辑</span>
                </button>
                <button
                  type="button"
                  class="is-nav-pill text-rose-600 dark:text-rose-400"
                  aria-label="删除官方题库"
                  @click="askDeleteBank(bank)"
                >
                  <Trash2 :size="12" aria-hidden="true" />
                </button>
              </div>
            </div>
          </div>
        </div>
      </GlassCard>

      <!-- 右栏：当前选中官方题库的题目批量运营台 -->
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-4 rounded-3xl p-5 sm:p-6"
      >
        <template v-if="selectedBank">
          <div class="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
            <div>
              <div class="text-xs font-semibold text-[var(--is-accent-primary)]">
                当前运营题库 · #{{ selectedBank.id }}
              </div>
              <h2 class="m-0 font-display text-lg font-extrabold">{{ selectedBank.title }}</h2>
            </div>

            <div class="flex flex-wrap items-center gap-2">
              <button
                v-if="selectedQuestionIds.length > 0"
                type="button"
                class="is-nav-pill text-rose-600 dark:text-rose-400"
                data-testid="admin-batch-delete-btn"
                @click="batchDeleteDialogOpen = true"
              >
                <Trash2 :size="13" aria-hidden="true" />
                <span>批量删除 ({{ selectedQuestionIds.length }})</span>
              </button>

              <GlassButton
                type="button"
                material="tinted"
                size="sm"
                class="bg-[var(--is-accent-primary)] text-white"
                data-testid="admin-create-question-btn"
                @click="openCreateQuestionModal"
              >
                新增官方题目
                <template #icon><FilePlus2 :size="14" aria-hidden="true" /></template>
              </GlassButton>
            </div>
          </div>

          <div class="flex flex-wrap items-center justify-between gap-2 border-y border-[var(--is-border-subtle)] py-3">
            <GlassCheckbox
              :model-value="allQuestionsSelected"
              :label="`全选当前列表 (${questions.length} 题)`"
              size="sm"
              :disabled="!questions.length"
              :theme="appearance.theme"
              @update:model-value="toggleSelectAllQuestions"
            />

            <div class="flex items-center gap-2">
              <GlassInput
                v-model="questionKeyword"
                name="adminQuestionKeyword"
                placeholder="搜索题目标题…"
                clearable
                size="sm"
                @keydown.enter="fetchBankQuestions(selectedBank.id)"
              />
              <button
                type="button"
                class="is-nav-pill"
                @click="fetchBankQuestions(selectedBank.id)"
              >
                搜索
              </button>
            </div>
          </div>

          <div v-if="loadingQuestions" class="py-10 text-center text-xs text-[var(--is-text-muted)]">
            正在同步题库下属题目…
          </div>

          <div
            v-else-if="!questions.length"
            class="rounded-2xl border border-dashed border-[var(--is-border-subtle)] px-4 py-10 text-center text-xs text-[var(--is-text-muted)]"
          >
            该官方题库暂未收录题目，可点击「新增官方题目」手动录入，或在左侧题库卡片点击「AI 导入」上传文档自动拆解。
          </div>

          <div v-else class="max-h-[520px] space-y-2.5 overflow-y-auto pr-1">
            <div
              v-for="q in questions"
              :key="q.id"
              class="flex items-start justify-between gap-3 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-3.5 text-xs"
              :data-testid="`admin-question-row-${q.id}`"
            >
              <div class="flex min-w-0 flex-1 items-start gap-2.5">
                <div class="pt-0.5">
                  <GlassCheckbox
                    :model-value="selectedQuestionIds.includes(q.id)"
                    :label="`#${q.id}`"
                    size="sm"
                    :theme="appearance.theme"
                    @update:model-value="toggleSelectQuestion(q.id, $event)"
                  />
                </div>

                <div class="min-w-0 flex-1 space-y-1">
                  <div class="flex flex-wrap items-center gap-1.5">
                    <strong class="text-sm text-[var(--is-text-primary)]">{{ q.title }}</strong>
                    <span class="rounded-full bg-[color-mix(in_srgb,var(--is-accent-primary)_14%,transparent)] px-2 py-0.5 text-[10px] font-bold text-[var(--is-accent-primary)]">
                      {{ q.questionType }}
                    </span>
                    <span class="rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_8%,transparent)] px-2 py-0.5 text-[10px] font-semibold">
                      {{ q.difficulty }}
                    </span>
                    <span
                      v-if="q.memberOnly"
                      class="rounded-full bg-amber-500/16 px-2 py-0.5 text-[10px] font-bold text-amber-700 dark:text-amber-300"
                    >
                      VIP 题目
                    </span>
                  </div>

                  <div v-if="(q.tagList ?? q.tags ?? []).length" class="flex flex-wrap gap-1">
                    <span
                      v-for="tag in q.tagList ?? q.tags ?? []"
                      :key="tag"
                      class="rounded-md border border-[var(--is-border-subtle)] px-1.5 py-0.5 text-[10px] text-[var(--is-text-muted)]"
                    >
                      {{ tag }}
                    </span>
                  </div>
                </div>
              </div>

              <div class="flex shrink-0 items-center gap-1.5">
                <button
                  type="button"
                  class="is-nav-pill"
                  @click="openEditQuestionModal(q)"
                >
                  <Edit3 :size="12" aria-hidden="true" />
                  <span>编辑</span>
                </button>
                <button
                  type="button"
                  class="is-nav-pill text-rose-600 dark:text-rose-400"
                  aria-label="删除单道官方题目"
                  @click="handleDeleteSingleQuestion(q)"
                >
                  <Trash2 :size="12" aria-hidden="true" />
                </button>
              </div>
            </div>
          </div>
        </template>

        <div v-else class="py-16 text-center text-xs text-[var(--is-text-muted)]">
          请先在左侧选择或创建一个官方题库以管理其下属题目。
        </div>
      </GlassCard>
    </div>

    <!-- 新建/编辑官方题库弹窗 -->
    <GlassDialog
      v-model="bankDialogOpen"
      :title="editingBankId ? '编辑官方题库' : '新建官方题库'"
      description="官方题库对全站候选人公开展示；开启 VIP 专享后非会员用户仅可见标题，题干与答案由后端统一鉴权保护。"
      confirm-label="关闭"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
    >
      <div class="space-y-4 py-2">
        <GlassInput
          v-model="bankTitle"
          name="officialBankTitle"
          label="官方题库名称"
          placeholder="例如：Spring Cloud 微服务高并发核心 100 问"
          clearable
          required
          data-testid="admin-bank-title-input"
        />

        <GlassInput
          v-model="bankDescription"
          name="officialBankDesc"
          label="题库简介"
          placeholder="简要描述考察技术栈与适用岗位人群"
          clearable
        />

        <GlassSelect
          v-model="bankStatus"
          label="发布状态"
          :options="bankStatusOptions"
        />

        <GlassSwitch
          v-model="bankMemberOnly"
          label="设为 VIP 会员专享题库"
          description="开启后普通免费用户在题库详情与 AI 面试筹备中将受到 40301 权限拦截"
          size="sm"
          :theme="appearance.theme"
        />
      </div>

      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" @click="bankDialogOpen = false">取消</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="savingBank"
            class="bg-[var(--is-accent-primary)] text-white"
            data-testid="admin-save-bank-btn"
            @click="handleSaveBank"
          >
            {{ savingBank ? '保存中…' : '确认保存' }}
          </GlassButton>
        </div>
      </template>
    </GlassDialog>

    <!-- 删除官方题库确认弹窗 -->
    <GlassDialog
      v-model="bankDeleteDialogOpen"
      alert
      title="确认删除官方题库？"
      :description="`删除「${bankDeleteTarget?.title ?? ''}」后将解除题库关联并同步更新检索索引。`"
      confirm-label="关闭"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
    >
      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" @click="bankDeleteDialogOpen = false">取消</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="deletingBank"
            class="bg-rose-600 text-white"
            @click="confirmDeleteBank"
          >
            {{ deletingBank ? '删除中…' : '确认删除' }}
          </GlassButton>
        </div>
      </template>
    </GlassDialog>

    <!-- 新建/编辑官方题目弹窗 -->
    <GlassDialog
      v-model="questionDialogOpen"
      :title="editingQuestionId ? '编辑官方题目' : '新增官方题目'"
      description="支持完整 Markdown 与多语言代码块；题目保存后将在同一事务内写入 Outbox 触发向量与词法索引更新。"
      confirm-label="关闭"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
    >
      <div class="max-h-[65vh] space-y-3.5 overflow-y-auto py-2 pr-1">
        <GlassInput
          v-model="qTitle"
          name="officialQuestionTitle"
          label="题目标题"
          placeholder="例如：为什么 Redis 单线程模型依然能支撑高吞吐？"
          clearable
          required
          data-testid="admin-question-title-input"
        />

        <div class="grid gap-3 sm:grid-cols-2">
          <GlassSelect
            v-model="qType"
            label="题型分类"
            :options="questionTypeOptions"
          />
          <GlassSelect
            v-model="qDifficulty"
            label="难度分级"
            :options="difficultyOptions"
          />
        </div>

        <GlassInput
          v-model="qTagsText"
          name="officialQuestionTags"
          label="知识点标签（逗号分隔）"
          placeholder="Redis, IO多路复用, 高并发"
          clearable
        />

        <div class="space-y-1">
          <label class="text-xs font-bold text-[var(--is-text-secondary)]">题干描述（Markdown）</label>
          <textarea
            v-model="qContent"
            rows="4"
            placeholder="补充考察背景、约束条件或代码示例…"
            class="is-paper-reading w-full resize-y p-3 text-xs leading-relaxed text-[var(--is-text-primary)] outline-none focus:border-[var(--is-accent-primary)]"
          />
        </div>

        <div class="space-y-1">
          <label class="text-xs font-bold text-[var(--is-text-secondary)]">标准参考解析（Markdown，选填）</label>
          <textarea
            v-model="qAnswer"
            rows="5"
            placeholder="撰写核心得分要点与原理解析（留空则保存 NULL，不伪造答案）…"
            class="is-paper-reading w-full resize-y p-3 text-xs leading-relaxed text-[var(--is-text-primary)] outline-none focus:border-[var(--is-accent-primary)]"
          />
        </div>

        <GlassSwitch
          v-model="qMemberOnly"
          label="单题设为 VIP 会员专享"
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
            data-testid="admin-save-question-btn"
            @click="handleSaveQuestion"
          >
            {{ savingQuestion ? '保存中…' : '保存题目' }}
          </GlassButton>
        </div>
      </template>
    </GlassDialog>

    <!-- 批量删除题目确认弹窗 -->
    <GlassDialog
      v-model="batchDeleteDialogOpen"
      alert
      title="确认批量删除官方题目？"
      :description="`即将永久删除已勾选的 ${selectedQuestionIds.length} 道官方题目，并同步清理检索索引。`"
      confirm-label="关闭"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
    >
      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" @click="batchDeleteDialogOpen = false">取消</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="deletingQuestions"
            class="bg-rose-600 text-white"
            data-testid="admin-confirm-batch-delete-btn"
            @click="confirmBatchDeleteQuestions"
          >
            {{ deletingQuestions ? '删除中…' : `确认删除 (${selectedQuestionIds.length})` }}
          </GlassButton>
        </div>
      </template>
    </GlassDialog>

    <!-- AI 文档导入向导 -->
    <ImportWizardDialog
      v-if="importTargetBank"
      v-model="importDialogOpen"
      :bank-id="importTargetBank.id"
      :bank-title="importTargetBank.title"
      @completed="handleImportCompleted"
    />
  </section>
</template>
