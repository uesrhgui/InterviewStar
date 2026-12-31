<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  GlassBadge,
  GlassButton,
  GlassCard,
  GlassInput,
  GlassSwipeList,
  GlassTabs,
  toast,
  type GlassSwipeListAction,
  type GlassSwipeListItem,
} from '@thegw/liquidglass-vue'
import {
  ArrowRight,
  BookMarked,
  BookOpen,
  FileUp,
  FolderPlus,
  Heart,
  Lock,
  Search,
  Sparkles,
  Trash2,
} from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import AppDialog from '@/components/common/AppDialog.vue'
import { createBank, deleteBank, listBanks, updateBank } from '@/api/questions'
import { listPracticeCollections, updateQuestionPractice } from '@/api/practice'
import type { PracticeCollectionItem, QuestionBank } from '@/api/types'
import EmptyStateCard from '@/components/common/EmptyStateCard.vue'
import ImportWizardDialog from './components/ImportWizardDialog.vue'
import { useAppearanceStore } from '@/stores/appearance'
import { usePracticeStore } from '@/stores/practice'

const COLLECTION_PAGE_SIZE = 12

const route = useRoute()
const router = useRouter()
const appearance = useAppearanceStore()
const practice = usePracticeStore()

const activeTab = ref<string | null>(route.path.startsWith('/my/banks') ? 'mine' : 'official')
const keyword = ref(typeof route.query.keyword === 'string' ? route.query.keyword : '')
const vipFilter = ref<'ALL' | 'FREE' | 'VIP'>('ALL')

const loading = ref(false)
const officialBanks = ref<QuestionBank[]>([])
const myBanks = ref<QuestionBank[]>([])
const favoriteItems = ref<PracticeCollectionItem[]>([])
const favoriteTotal = ref(0)
const mistakeItems = ref<PracticeCollectionItem[]>([])
const mistakeTotal = ref(0)

// 新建/编辑个人题库弹窗
const bankDialogOpen = ref(false)
const editingBankId = ref<number | null>(null)
const bankTitle = ref('')
const bankDescription = ref('')
const savingBank = ref(false)

// 导入弹窗
const importDialogOpen = ref(false)
const importTargetBank = ref<QuestionBank | null>(null)

// 删除确认弹窗
const deleteTarget = ref<QuestionBank | null>(null)
const deleteDialogOpen = ref(false)
const deleting = ref(false)

const tabs = [
  { value: 'official', label: '官方题库广场' },
  { value: 'mine', label: '我的私人题库' },
  { value: 'collections', label: '收藏夹与错题本' },
] as const

const filteredOfficialBanks = computed(() => {
  if (vipFilter.value === 'VIP') return officialBanks.value.filter((b) => Boolean(b.memberOnly))
  if (vipFilter.value === 'FREE') return officialBanks.value.filter((b) => !b.memberOnly)
  return officialBanks.value
})

const myBankSwipeItems = computed<GlassSwipeListItem[]>(() =>
  myBanks.value.map((bank) => ({
    id: bank.id,
    title: bank.title,
    description: bank.description || '私人题库 · 支持手动录题与 PDF/DOCX/MD 智能导入',
    actions: [
      { id: 'import', label: 'AI导入', color: '#0b99b8' },
      { id: 'edit', label: '编辑', color: '#1463df' },
      { id: 'delete', label: '删除', color: '#dc2626' },
    ],
  })),
)

const myBankMap = computed(() => new Map(myBanks.value.map((b) => [b.id, b])))

function difficultyLabel(val?: string): string {
  if (!val) return ''
  return { EASY: '简单', MEDIUM: '中等', HARD: '困难' }[val] ?? val
}

function typeLabel(val?: string): string {
  if (!val) return ''
  return { BASIC: '基础', EXPERIENCE: '实战', DESIGN: '设计', ALGORITHM: '算法' }[val] ?? val
}

function questionPracticeRoute(item: PracticeCollectionItem) {
  if (item.accessible === false) {
    return '/membership'
  }
  return item.bankId
    ? { path: `/practice/question/${item.questionId}`, query: { bankId: String(item.bankId) } }
    : `/practice/question/${item.questionId}`
}

async function loadCollections() {
  await practice.migrateLegacyLocalIfNeeded()
  const kw = keyword.value.trim() || undefined
  const [favPage, misPage] = await Promise.all([
    listPracticeCollections({ type: 'FAVORITE', keyword: kw, page: 1, size: COLLECTION_PAGE_SIZE }),
    listPracticeCollections({ type: 'MISTAKE', keyword: kw, page: 1, size: COLLECTION_PAGE_SIZE }),
  ])
  favoriteItems.value = Array.isArray(favPage?.records) ? favPage.records : []
  favoriteTotal.value =
    typeof favPage?.total === 'number' ? favPage.total : favoriteItems.value.length
  mistakeItems.value = Array.isArray(misPage?.records) ? misPage.records : []
  mistakeTotal.value =
    typeof misPage?.total === 'number' ? misPage.total : mistakeItems.value.length
}

async function removeCollectionItem(questionId: number, kind: 'FAVORITE' | 'MISTAKE') {
  try {
    if (kind === 'FAVORITE') {
      await updateQuestionPractice(questionId, { favorited: false })
    } else {
      await updateQuestionPractice(questionId, { mistake: false })
    }
    await Promise.all([loadCollections(), practice.refreshSummary().catch(() => null)])
  } catch (error) {
    toast({
      title: '更新失败',
      description: error instanceof ApiError ? error.message : '请稍后重试',
      type: 'error',
    })
  }
}

async function fetchBanks() {
  loading.value = true
  try {
    if (activeTab.value === 'mine') {
      const page = await listBanks('MINE', keyword.value.trim(), 1, 50)
      myBanks.value = page.records ?? []
    } else if (activeTab.value === 'official') {
      const page = await listBanks('OFFICIAL', keyword.value.trim(), 1, 50)
      officialBanks.value = page.records ?? []
    } else if (activeTab.value === 'collections') {
      await loadCollections()
    }
  } catch (error) {
    const msg = error instanceof ApiError ? error.message : '加载题库列表失败'
    toast({ title: '加载失败', description: msg, type: 'error' })
  } finally {
    loading.value = false
  }
}

function openCreateBank() {
  editingBankId.value = null
  bankTitle.value = ''
  bankDescription.value = ''
  bankDialogOpen.value = true
}

function openEditBank(bank: QuestionBank) {
  editingBankId.value = bank.id
  bankTitle.value = bank.title
  bankDescription.value = bank.description ?? ''
  bankDialogOpen.value = true
}

async function handleSaveBank() {
  const title = bankTitle.value.trim()
  if (!title) {
    toast({ title: '请输入题库标题', type: 'warning' })
    return
  }
  savingBank.value = true
  try {
    if (editingBankId.value) {
      await updateBank(editingBankId.value, {
        title,
        description: bankDescription.value.trim(),
      })
      toast({ title: '个人题库已更新', type: 'success' })
    } else {
      await createBank({ title, description: bankDescription.value.trim() }, false)
      toast({ title: '个人题库创建成功', type: 'success' })
    }
    bankDialogOpen.value = false
    await fetchBanks()
  } catch (error) {
    toast({
      title: '保存失败',
      description: error instanceof ApiError ? error.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    savingBank.value = false
  }
}

function openImportFor(bank: QuestionBank) {
  importTargetBank.value = bank
  importDialogOpen.value = true
}

function askDeleteBank(bank: QuestionBank) {
  deleteTarget.value = bank
  deleteDialogOpen.value = true
}

async function confirmDeleteBank() {
  if (!deleteTarget.value) return
  deleting.value = true
  try {
    await deleteBank(deleteTarget.value.id)
    toast({ title: `已删除题库「${deleteTarget.value.title}」`, type: 'success' })
    myBanks.value = myBanks.value.filter((b) => b.id !== deleteTarget.value!.id)
    deleteDialogOpen.value = false
    deleteTarget.value = null
  } catch (error) {
    toast({
      title: '删除失败',
      description: error instanceof ApiError ? error.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    deleting.value = false
  }
}

function handleSwipeAction(action: GlassSwipeListAction, item: GlassSwipeListItem) {
  const bank = myBankMap.value.get(Number(item.id))
  if (!bank) return
  if (action.id === 'import') openImportFor(bank)
  else if (action.id === 'edit') openEditBank(bank)
  else if (action.id === 'delete') askDeleteBank(bank)
}

watch(
  () => route.path,
  (path) => {
    if (path.startsWith('/my/banks') && activeTab.value !== 'mine') {
      activeTab.value = 'mine'
    } else if (path === '/banks' && activeTab.value === 'mine') {
      activeTab.value = 'official'
    }
  },
)

watch(activeTab, (tab) => {
  if (tab === 'mine' && !route.path.startsWith('/my/banks')) {
    void router.replace('/my/banks')
  } else if (tab === 'official' && route.path.startsWith('/my/banks')) {
    void router.replace('/banks')
  }
  if (tab === 'official' || tab === 'mine' || tab === 'collections') {
    void fetchBanks()
  }
})

onMounted(() => {
  void fetchBanks()
})
</script>

<template>
  <div class="space-y-6">
    <!-- 顶部题库广场头卡 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-5 rounded-3xl p-5 sm:p-6"
    >
      <div class="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div class="space-y-1">
          <div class="flex items-center gap-2">
            <BookOpen :size="18" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
            <h1 class="m-0 font-display text-2xl font-extrabold">题库与知识沉淀中心</h1>
          </div>
          <p class="m-0 text-xs text-[var(--is-text-secondary)]">
            官方精选高质量八股与场景题库，配合私人题库 AI 导题与云端收藏/错题管理。
          </p>
        </div>

        <GlassButton
          size="md"
          material="tinted"
          icon-position="start"
          class="bg-[var(--is-accent-primary)] text-white"
          data-testid="create-personal-bank-btn"
          @click="openCreateBank"
        >
          <template #icon><FolderPlus :size="15" aria-hidden="true" /></template>
          新建个人题库
        </GlassButton>
      </div>

      <div class="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <GlassTabs
          v-model="activeTab"
          :options="tabs"
          label="切换题库视图"
          size="md"
          data-testid="banks-scope-tabs"
        />

        <div class="flex flex-wrap items-center gap-2.5">
          <div class="w-full sm:w-68">
            <GlassInput
              v-model="keyword"
              type="search"
              :placeholder="
                activeTab === 'collections' ? '按收藏或错题标题检索…' : '按题库标题或关键词检索…'
              "
              clearable
              clear-label="清空搜索"
              size="sm"
              @keyup.enter="fetchBanks"
            >
              <template #start><Search :size="14" aria-hidden="true" /></template>
            </GlassInput>
          </div>
          <GlassButton size="sm" @click="fetchBanks">搜索</GlassButton>
        </div>
      </div>

      <!-- 官方题库 VIP 筛选条 -->
      <div v-if="activeTab === 'official'" class="flex flex-wrap items-center gap-2">
        <button
          v-for="chip in [
            { value: 'ALL', label: '全部官方题库' },
            { value: 'FREE', label: '免费开放' },
            { value: 'VIP', label: 'VIP 会员专享' },
          ] as const"
          :key="chip.value"
          type="button"
          class="is-nav-pill"
          :class="{ 'is-nav-pill--primary': vipFilter === chip.value }"
          @click="vipFilter = chip.value"
        >
          {{ chip.label }}
        </button>
      </div>
    </GlassCard>

    <!-- 1. 官方题库网格 -->
    <section v-if="activeTab === 'official'">
      <div
        v-if="filteredOfficialBanks.length"
        class="grid gap-6 sm:grid-cols-2 lg:grid-cols-3"
        data-testid="official-banks-grid"
      >
        <GlassCard
          v-for="bank in filteredOfficialBanks"
          :key="bank.id"
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          except="[data-glass-host]"
          class="flex flex-col justify-between gap-4 rounded-3xl p-5"
        >
          <div class="space-y-2.5">
            <div class="flex items-center justify-between gap-2">
              <span class="text-xs font-semibold text-[var(--is-accent-primary)]">官方精选</span>
              <GlassBadge
                v-if="bank.memberOnly"
                :text="bank.accessible === false ? 'VIP 锁定' : 'VIP 专享'"
                :speed="0.25"
                class="bg-amber-600 text-white"
              />
              <span
                v-else
                class="rounded-full bg-emerald-500/15 px-2.5 py-0.5 text-[11px] font-semibold text-emerald-700 dark:text-emerald-300"
              >
                免费开放
              </span>
            </div>

            <h2 class="m-0 text-lg font-bold leading-snug">{{ bank.title }}</h2>
            <p class="m-0 line-clamp-3 text-xs leading-relaxed text-[var(--is-text-secondary)]">
              {{ bank.description || '涵盖高频核心知识点，支持顺序/随机沉浸刷题与 AI 面试定向抽题。' }}
            </p>
          </div>

          <div class="flex items-center justify-between border-t border-[var(--is-border-subtle)] pt-3.5">
            <span class="inline-flex items-center gap-1 text-xs text-[var(--is-text-muted)]">
              <Lock v-if="bank.accessible === false" :size="12" class="text-amber-500" aria-hidden="true" />
              {{ bank.accessible === false ? '需开通会员解锁详情' : '点击进入刷题' }}
            </span>
            <GlassButton
              size="sm"
              :material="bank.accessible === false ? 'clear' : 'tinted'"
              :class="bank.accessible === false ? '' : 'bg-[var(--is-accent-primary)] text-white'"
              @click="router.push(`/banks/${bank.id}`)"
            >
              {{ bank.accessible === false ? '查看解锁' : '进入题库' }}
              <template #icon><ArrowRight :size="13" aria-hidden="true" /></template>
            </GlassButton>
          </div>
        </GlassCard>
      </div>

      <EmptyStateCard
        v-else
        :title="loading ? '正在加载官方题库…' : '未找到匹配的官方题库'"
        description="你可以更换检索关键词，或在「我的私人题库」导入个人面经资料。"
        action-label="前往我的题库"
        @action="activeTab = 'mine'"
      />
    </section>

    <!-- 2. 我的私人题库（GlassSwipeList 左滑快捷操作 + 桌面端直达按钮） -->
    <section v-else-if="activeTab === 'mine'" class="space-y-4">
      <GlassCard
        v-if="myBanks.length"
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-3 rounded-3xl p-5"
      >
        <div class="flex items-center justify-between text-xs text-[var(--is-text-muted)]">
          <span>左滑条目可快速触发 AI 导入、编辑或删除（也可直接使用右侧按钮）</span>
          <span>共 {{ myBanks.length }} 个私人题库</span>
        </div>

        <GlassSwipeList
          :items="myBankSwipeItems"
          aria-label="我的私人题库列表"
          exit-animation="liquid"
          :gap="12"
          :radius="20"
          :tint="appearance.cardTint"
          :blur="appearance.cardBlur"
          open-label="展开操作"
          close-label="收起操作"
          data-testid="my-banks-swipe-list"
          @action="handleSwipeAction"
        >
          <template #leading>
            <span
              class="grid size-10 shrink-0 place-items-center rounded-2xl bg-[color-mix(in_srgb,var(--is-accent-primary)_14%,transparent)] text-[var(--is-accent-primary)]"
            >
              <BookMarked :size="18" aria-hidden="true" />
            </span>
          </template>
          <template #trailing="{ item }">
            <div class="flex flex-wrap items-center gap-1.5">
              <button
                type="button"
                class="is-nav-pill"
                @click.stop="openImportFor(myBankMap.get(Number(item.id))!)"
              >
                <FileUp :size="13" aria-hidden="true" />
                <span>AI 导入</span>
              </button>
              <button
                type="button"
                class="is-nav-pill is-nav-pill--primary"
                @click.stop="router.push(`/my/banks/${item.id}`)"
              >
                <span>进入</span>
              </button>
              <button
                type="button"
                class="is-nav-pill text-rose-600 dark:text-rose-400"
                aria-label="删除题库"
                @click.stop="askDeleteBank(myBankMap.get(Number(item.id))!)"
              >
                <Trash2 :size="13" aria-hidden="true" />
              </button>
            </div>
          </template>
        </GlassSwipeList>
      </GlassCard>

      <EmptyStateCard
        v-else
        :title="loading ? '正在加载你的私人题库…' : '还没有创建私人题库'"
        description="创建一个私人题库后，可以手动录题，或直接上传 PDF / DOCX / Markdown 文档由 AI 自动拆解建库。"
        action-label="立即新建个人题库"
        @action="openCreateBank"
      />
    </section>

    <!-- 3. 云端收藏夹与专属错题本 -->
    <section v-else class="grid gap-6 md:grid-cols-2">
      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-4 rounded-3xl p-5 sm:p-6"
      >
        <div class="flex items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <Heart :size="17" class="text-rose-500" aria-hidden="true" />
            <h2 class="m-0 text-base font-bold">题目收藏夹</h2>
          </div>
          <span
            class="inline-flex items-center rounded-full bg-rose-500/14 px-2.5 py-0.5 text-[11px] font-semibold text-rose-600 dark:text-rose-300"
            data-testid="favorites-count-badge"
          >
            云端同步 · {{ favoriteTotal }}
          </span>
        </div>

        <div v-if="favoriteItems.length" class="space-y-2" data-testid="favorites-list">
          <div
            v-for="item in favoriteItems"
            :key="item.questionId"
            class="flex items-center justify-between gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-3.5 py-2.5 transition-colors hover:border-[var(--is-accent-primary)]"
          >
            <button
              type="button"
              class="min-w-0 flex-1 cursor-pointer border-0 bg-transparent p-0 text-left text-[var(--is-text-primary)]"
              @click="router.push(questionPracticeRoute(item))"
            >
              <div class="flex items-center gap-1.5">
                <span class="truncate text-sm font-semibold">{{ item.title }}</span>
                <span
                  v-if="item.memberOnly && item.accessible === false"
                  class="inline-flex shrink-0 items-center gap-0.5 rounded-full bg-amber-500/15 px-2 py-0.5 text-[10px] font-semibold text-amber-700 dark:text-amber-300"
                >
                  <Lock :size="10" aria-hidden="true" />
                  VIP 锁定
                </span>
              </div>
              <div class="mt-0.5 flex flex-wrap items-center gap-1.5 text-[11px] text-[var(--is-text-muted)]">
                <span>#{{ item.questionId }}</span>
                <span v-if="item.difficulty">· {{ difficultyLabel(item.difficulty) }}</span>
                <span v-if="item.questionType">· {{ typeLabel(item.questionType) }}</span>
                <span v-if="item.hasNote" class="text-[var(--is-accent-primary)]">· 含个人笔记</span>
              </div>
            </button>
            <div class="flex shrink-0 items-center gap-1.5">
              <button
                type="button"
                class="is-nav-pill text-[var(--is-accent-primary)]"
                @click="router.push(questionPracticeRoute(item))"
              >
                {{ item.accessible === false ? '去解锁 →' : '继续刷题 →' }}
              </button>
              <button
                type="button"
                class="is-nav-pill text-[var(--is-text-muted)] hover:text-rose-600"
                aria-label="取消收藏"
                :data-testid="`remove-favorite-${item.questionId}`"
                @click="removeCollectionItem(item.questionId, 'FAVORITE')"
              >
                <Trash2 :size="13" aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>
        <p v-else class="m-0 py-6 text-center text-xs text-[var(--is-text-muted)]">
          {{ loading ? '正在同步收藏题目…' : '暂无收藏题目，在题库列表或沉浸刷题页点击「收藏」即可沉淀到这里。' }}
        </p>
      </GlassCard>

      <GlassCard
        :tint="appearance.cardTint"
        :blur="appearance.cardBlur"
        except="[data-glass-host]"
        class="space-y-4 rounded-3xl p-5 sm:p-6"
      >
        <div class="flex items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <Sparkles :size="17" class="text-amber-500" aria-hidden="true" />
            <h2 class="m-0 text-base font-bold">专属错题本</h2>
          </div>
          <span
            class="inline-flex items-center rounded-full bg-amber-500/15 px-2.5 py-0.5 text-[11px] font-semibold text-amber-700 dark:text-amber-300"
            data-testid="mistakes-count-badge"
          >
            云端同步 · {{ mistakeTotal }}
          </span>
        </div>

        <div v-if="mistakeItems.length" class="space-y-2" data-testid="mistakes-list">
          <div
            v-for="item in mistakeItems"
            :key="item.questionId"
            class="flex items-center justify-between gap-2 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] px-3.5 py-2.5 transition-colors hover:border-amber-500"
          >
            <button
              type="button"
              class="min-w-0 flex-1 cursor-pointer border-0 bg-transparent p-0 text-left text-[var(--is-text-primary)]"
              @click="router.push(questionPracticeRoute(item))"
            >
              <div class="flex items-center gap-1.5">
                <span class="truncate text-sm font-semibold">{{ item.title }}</span>
                <span
                  v-if="item.memberOnly && item.accessible === false"
                  class="inline-flex shrink-0 items-center gap-0.5 rounded-full bg-amber-500/15 px-2 py-0.5 text-[10px] font-semibold text-amber-700 dark:text-amber-300"
                >
                  <Lock :size="10" aria-hidden="true" />
                  VIP 锁定
                </span>
              </div>
              <div class="mt-0.5 flex flex-wrap items-center gap-1.5 text-[11px] text-[var(--is-text-muted)]">
                <span>#{{ item.questionId }}</span>
                <span v-if="item.difficulty">· {{ difficultyLabel(item.difficulty) }}</span>
                <span v-if="item.questionType">· {{ typeLabel(item.questionType) }}</span>
                <span v-if="item.hasNote" class="text-[var(--is-accent-primary)]">· 含个人笔记</span>
              </div>
            </button>
            <div class="flex shrink-0 items-center gap-1.5">
              <button
                type="button"
                class="is-nav-pill text-amber-700 dark:text-amber-300"
                @click="router.push(questionPracticeRoute(item))"
              >
                {{ item.accessible === false ? '去解锁 →' : '重刷巩固 →' }}
              </button>
              <button
                type="button"
                class="is-nav-pill text-[var(--is-text-muted)] hover:text-rose-600"
                aria-label="移出错题本"
                :data-testid="`remove-mistake-${item.questionId}`"
                @click="removeCollectionItem(item.questionId, 'MISTAKE')"
              >
                <Trash2 :size="13" aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>
        <p v-else class="m-0 py-6 text-center text-xs text-[var(--is-text-muted)]">
          {{ loading ? '正在同步错题记录…' : '错题本为空，遇到答不顺的题目记得一键加入错题本反复强化。' }}
        </p>
      </GlassCard>
    </section>

    <!-- 新建/编辑个人题库弹窗 -->
    <AppDialog
      v-model="bankDialogOpen"
      :title="editingBankId ? '编辑个人题库' : '新建个人题库'"
      description="个人题库默认仅本人可见（PRIVATE），可用于 AI 面试定向出题与文档导入。"
      confirm-label="关闭"
    >
      <div class="space-y-4 py-2">
        <GlassInput
          v-model="bankTitle"
          label="题库名称"
          placeholder="例如：我的秋招 Java 高并发面经"
          clearable
          required
          data-testid="bank-title-input"
        />
        <GlassInput
          v-model="bankDescription"
          label="题库简介"
          placeholder="简述题目来源、岗位方向或复习重点"
          clearable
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
            data-testid="confirm-save-bank-btn"
            @click="handleSaveBank"
          >
            {{ savingBank ? '保存中…' : '确认保存' }}
          </GlassButton>
        </div>
      </template>
    </AppDialog>

    <!-- 删除确认弹窗 -->
    <AppDialog
      v-model="deleteDialogOpen"
      alert
      title="确认删除个人题库？"
      :description="`删除「${deleteTarget?.title ?? ''}」后将清理题库与关联的孤立个人题目，此操作不可撤销。`"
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
            data-testid="confirm-delete-bank-btn"
            @click="confirmDeleteBank"
          >
            {{ deleting ? '删除中…' : '确认删除' }}
          </GlassButton>
        </div>
      </template>
    </AppDialog>

    <!-- AI 导入向导 -->
    <ImportWizardDialog
      v-if="importTargetBank"
      v-model="importDialogOpen"
      :bank-id="importTargetBank.id"
      :bank-title="importTargetBank.title"
      @completed="fetchBanks"
    />
  </div>
</template>
