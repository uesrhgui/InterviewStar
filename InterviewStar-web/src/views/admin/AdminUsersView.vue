<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  GlassButton,
  GlassCard,
  GlassDialog,
  GlassInput,
  GlassSelect,
  GlassSlideToConfirm,
  toast,
} from '@thegw/liquidglass-vue'
import {
  ChevronLeft,
  ChevronRight,
  Crown,
  Edit3,
  RotateCcw,
  Search,
  Trash2,
  UserPlus,
  UserRound,
  Users,
} from 'lucide-vue-next'
import { createUser, deleteUser, listUsers, updateUser } from '@/api/admin'
import { ApiError } from '@/api/client'
import type { ManagedUser, UserRole } from '@/api/types'
import { useAppearanceStore } from '@/stores/appearance'
import { useAuthStore } from '@/stores/auth'

/** 后端 UserController.listUserVOByPage 限制 pageSize <= 20 */
const PAGE_SIZE = 10

const auth = useAuthStore()
const appearance = useAppearanceStore()

const loading = ref(true)
const users = ref<ManagedUser[]>([])
const total = ref(0)
const currentPage = ref(1)

const filterAccount = ref('')
const filterName = ref('')
const filterRole = ref<string | null>('ALL')

// 新增 / 编辑用户弹窗
const formDialogOpen = ref(false)
const editingUser = ref<ManagedUser | null>(null)
const formAccount = ref('')
const formName = ref('')
const formAvatar = ref('')
const formProfile = ref('')
const formRole = ref<string | null>('USER')
const savingUser = ref(false)

// 危险删除弹窗（含 GlassSlideToConfirm 防误触）
const deleteTarget = ref<ManagedUser | null>(null)
const deleteDialogOpen = ref(false)

const roleFilterOptions = [
  { value: 'ALL', label: '全部角色' },
  { value: 'USER', label: 'USER · 普通用户' },
  { value: 'ADMIN', label: 'ADMIN · 系统管理员' },
  { value: 'BAN', label: 'BAN · 封禁限制' },
]

const roleEditOptions = [
  { value: 'USER', label: 'USER · 普通用户' },
  { value: 'ADMIN', label: 'ADMIN · 系统管理员' },
  { value: 'BAN', label: 'BAN · 封禁账号（禁止访问）' },
]

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

function isVipActive(expireAt?: string): boolean {
  if (!expireAt) return false
  const ts = Date.parse(expireAt)
  return Number.isFinite(ts) && ts > Date.now()
}

function formatDateTime(iso?: string): string {
  if (!iso) return '—'
  const normalized = iso.replace('T', ' ')
  return normalized.length > 16 ? normalized.slice(0, 16) : normalized
}

function roleBadgeMeta(role: UserRole | string) {
  if (role === 'ADMIN') {
    return {
      label: 'ADMIN',
      cls: 'bg-sky-500/16 text-sky-700 dark:text-sky-300',
    }
  }
  if (role === 'BAN') {
    return {
      label: 'BAN 封禁',
      cls: 'bg-rose-500/16 text-rose-700 dark:text-rose-300',
    }
  }
  return {
    label: 'USER',
    cls: 'bg-emerald-500/14 text-emerald-700 dark:text-emerald-300',
  }
}

async function fetchUsers(page = 1) {
  loading.value = true
  currentPage.value = page
  try {
    const res = await listUsers({
      userAccount: filterAccount.value.trim() || undefined,
      userName: filterName.value.trim() || undefined,
      userRole:
        filterRole.value && filterRole.value !== 'ALL'
          ? (filterRole.value as UserRole)
          : undefined,
      current: page,
      pageSize: PAGE_SIZE,
      sortField: 'createTime',
      sortOrder: 'descend',
    })
    users.value = res.records ?? []
    total.value = Number(res.total ?? users.value.length)
  } catch (err) {
    toast({
      title: '加载用户列表失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    loading.value = false
  }
}

function handleResetFilters() {
  filterAccount.value = ''
  filterName.value = ''
  filterRole.value = 'ALL'
  void fetchUsers(1)
}

function openCreateUserModal() {
  editingUser.value = null
  formAccount.value = ''
  formName.value = ''
  formAvatar.value = ''
  formProfile.value = ''
  formRole.value = 'USER'
  formDialogOpen.value = true
}

function openEditUserModal(u: ManagedUser) {
  editingUser.value = u
  formAccount.value = u.userAccount
  formName.value = u.userName ?? ''
  formAvatar.value = u.userAvatar ?? ''
  formProfile.value = u.userProfile ?? ''
  formRole.value = u.userRole || 'USER'
  formDialogOpen.value = true
}

async function handleSaveUser() {
  if (savingUser.value) return
  const role = ((formRole.value as UserRole) || 'USER')

  if (!editingUser.value && formAccount.value.trim().length < 4) {
    toast({
      title: '登录账号过短',
      description: '用户账号长度不能少于 4 个字符。',
      type: 'error',
    })
    return
  }

  savingUser.value = true
  try {
    if (editingUser.value) {
      await updateUser({
        id: editingUser.value.id,
        userName: formName.value.trim() || undefined,
        userAvatar: formAvatar.value.trim() || undefined,
        userProfile: formProfile.value.trim() || undefined,
        userRole: role,
      })
      toast({
        title: '用户资料与角色权限已更新',
        description: '身份服务按请求实时鉴权，角色变更立即生效。',
        type: 'success',
      })
    } else {
      await createUser({
        userAccount: formAccount.value.trim(),
        userName: formName.value.trim() || undefined,
        userAvatar: formAvatar.value.trim() || undefined,
        userRole: role,
      })
      toast({
        title: '新用户已创建',
        description: '默认初始密码为 12345678（管理员创建账号不自动赠送 30 天会员）。',
        type: 'success',
      })
    }
    formDialogOpen.value = false
    await fetchUsers(editingUser.value ? currentPage.value : 1)
  } catch (err) {
    toast({
      title: '保存用户失败',
      description: err instanceof ApiError ? err.message : '请稍后重试',
      type: 'error',
    })
  } finally {
    savingUser.value = false
  }
}

function askDeleteUser(u: ManagedUser) {
  deleteTarget.value = u
  deleteDialogOpen.value = true
}

async function confirmSlideDeleteUser() {
  const target = deleteTarget.value
  if (!target) return
  await deleteUser(target.id)
  deleteDialogOpen.value = false
  deleteTarget.value = null
  toast({
    title: `用户 @${target.userAccount} 已删除`,
    description: '该操作已写入管理员审计日志。',
    type: 'success',
  })
  await fetchUsers(currentPage.value)
}

function handleSlideDeleteError(err: unknown) {
  toast({
    title: '删除用户失败',
    description: err instanceof ApiError ? err.message : '请稍后重试',
    type: 'error',
  })
}

onMounted(() => {
  void fetchUsers(1)
})
</script>

<template>
  <section class="space-y-5 pb-8" data-testid="admin-users-view">
    <!-- 顶部多条件检索与新建用户工具栏 -->
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      except="[data-glass-host]"
      class="space-y-4 rounded-3xl p-5 sm:p-6"
    >
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex items-center gap-2">
          <Users :size="18" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
          <h2 class="m-0 font-display text-base font-bold">全站账号与角色权限治理</h2>
          <span class="rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_8%,transparent)] px-2.5 py-0.5 text-xs font-semibold tabular-nums" data-testid="admin-users-total">
            共 {{ total }} 人
          </span>
        </div>

        <GlassButton
          type="button"
          material="tinted"
          size="sm"
          class="bg-[var(--is-accent-primary)] text-white"
          data-testid="admin-open-create-user-btn"
          @click="openCreateUserModal"
        >
          新增用户
          <template #icon><UserPlus :size="14" aria-hidden="true" /></template>
        </GlassButton>
      </div>

      <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-[1fr_1fr_200px_auto]">
        <GlassInput
          v-model="filterAccount"
          name="filterUserAccount"
          placeholder="按登录账号检索…"
          clearable
          size="sm"
          @keydown.enter="fetchUsers(1)"
        >
          <template #start><Search :size="14" aria-hidden="true" /></template>
        </GlassInput>

        <GlassInput
          v-model="filterName"
          name="filterUserName"
          placeholder="按用户昵称检索…"
          clearable
          size="sm"
          @keydown.enter="fetchUsers(1)"
        />

        <GlassSelect
          v-model="filterRole"
          label="角色筛选"
          :options="roleFilterOptions"
          compact
        />

        <div class="flex items-center gap-2">
          <button
            type="button"
            class="is-nav-pill is-nav-pill--primary"
            data-testid="admin-search-users-btn"
            @click="fetchUsers(1)"
          >
            查询
          </button>
          <button type="button" class="is-nav-pill" @click="handleResetFilters">
            <RotateCcw :size="13" aria-hidden="true" />
            <span>重置</span>
          </button>
        </div>
      </div>
    </GlassCard>

    <!-- 用户语义化玻璃数据表 -->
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
              <th class="px-5 py-3.5">用户 / 头像</th>
              <th class="px-4 py-3.5">角色权限</th>
              <th class="px-4 py-3.5">账号状态</th>
              <th class="px-4 py-3.5">会员权益到期</th>
              <th class="px-4 py-3.5">注册时间</th>
              <th class="px-5 py-3.5 text-right">治理操作</th>
            </tr>
          </thead>

          <tbody v-if="users.length" class="divide-y divide-[var(--is-border-subtle)]">
            <tr
              v-for="u in users"
              :key="u.id"
              class="transition-colors hover:bg-[color-mix(in_srgb,var(--is-accent-primary)_5%,transparent)]"
              :data-testid="`admin-user-row-${u.id}`"
            >
              <td class="px-5 py-3.5">
                <div class="flex items-center gap-3">
                  <img
                    v-if="u.userAvatar"
                    :src="u.userAvatar"
                    :alt="u.userName || u.userAccount"
                    class="size-9 shrink-0 rounded-full border border-[var(--is-border-subtle)] object-cover"
                    data-testid="admin-user-avatar-img"
                  />
                  <span
                    v-else
                    class="grid size-9 shrink-0 place-items-center rounded-full bg-[color-mix(in_srgb,var(--is-accent-primary)_14%,transparent)] font-bold text-[var(--is-accent-primary)]"
                  >
                    <UserRound :size="16" aria-hidden="true" />
                  </span>

                  <div class="min-w-0">
                    <div class="flex items-center gap-1.5">
                      <strong class="truncate text-sm text-[var(--is-text-primary)]">
                        {{ u.userName || u.userAccount }}
                      </strong>
                      <span class="font-mono text-[11px] text-[var(--is-text-muted)]">#{{ u.id }}</span>
                    </div>
                    <div class="truncate font-mono text-[11px] text-[var(--is-text-muted)]">
                      @{{ u.userAccount }}
                    </div>
                  </div>
                </div>
              </td>

              <td class="px-4 py-3.5">
                <span
                  class="inline-flex items-center rounded-full px-2.5 py-0.5 text-[11px] font-bold"
                  :class="roleBadgeMeta(u.userRole).cls"
                >
                  {{ roleBadgeMeta(u.userRole).label }}
                </span>
              </td>

              <td class="px-4 py-3.5">
                <span
                  class="rounded-full px-2 py-0.5 text-[11px] font-semibold"
                  :class="
                    u.status === 'DISABLED' || u.userRole === 'BAN'
                      ? 'bg-rose-500/15 text-rose-700 dark:text-rose-300'
                      : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                  "
                >
                  {{ u.status === 'DISABLED' ? 'DISABLED' : 'ENABLED' }}
                </span>
              </td>

              <td class="px-4 py-3.5">
                <span
                  v-if="isVipActive(u.memberExpireAt)"
                  class="inline-flex items-center gap-1 font-semibold text-amber-600 dark:text-amber-400"
                >
                  <Crown :size="12" aria-hidden="true" />
                  <span>{{ formatDateTime(u.memberExpireAt) }}</span>
                </span>
                <span v-else class="text-[var(--is-text-muted)]">
                  {{ u.memberExpireAt ? `已过期 (${formatDateTime(u.memberExpireAt)})` : '未开通' }}
                </span>
              </td>

              <td class="px-4 py-3.5 font-mono text-[11px] text-[var(--is-text-muted)]">
                {{ formatDateTime(u.createTime) }}
              </td>

              <td class="px-5 py-3.5 text-right">
                <div class="inline-flex items-center gap-1.5">
                  <button
                    type="button"
                    class="is-nav-pill"
                    :data-testid="`admin-edit-user-${u.id}`"
                    @click="openEditUserModal(u)"
                  >
                    <Edit3 :size="12" aria-hidden="true" />
                    <span>编辑</span>
                  </button>

                  <button
                    type="button"
                    class="is-nav-pill text-rose-600 dark:text-rose-400"
                    :disabled="u.id === auth.user?.id"
                    :title="u.id === auth.user?.id ? '不能删除当前正在登录的管理员本人' : '删除该用户'"
                    :data-testid="`admin-delete-user-${u.id}`"
                    @click="askDeleteUser(u)"
                  >
                    <Trash2 :size="12" aria-hidden="true" />
                  </button>
                </div>
              </td>
            </tr>
          </tbody>

          <tbody v-else>
            <tr>
              <td colspan="6" class="px-5 py-12 text-center text-xs text-[var(--is-text-muted)]">
                {{ loading ? '正在加载用户数据…' : '未查询到符合条件的用户记录' }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 分页底栏 -->
      <div
        v-if="totalPages > 1"
        class="flex items-center justify-between border-t border-[var(--is-border-subtle)] px-5 py-3.5 text-xs"
      >
        <span class="text-[var(--is-text-muted)] tabular-nums">
          第 {{ currentPage }} / {{ totalPages }} 页（每页 {{ PAGE_SIZE }} 条）
        </span>
        <div class="flex items-center gap-2">
          <button
            type="button"
            class="is-nav-pill"
            :disabled="currentPage <= 1 || loading"
            @click="fetchUsers(currentPage - 1)"
          >
            <ChevronLeft :size="13" aria-hidden="true" />
            <span>上一页</span>
          </button>
          <button
            type="button"
            class="is-nav-pill"
            :disabled="currentPage >= totalPages || loading"
            @click="fetchUsers(currentPage + 1)"
          >
            <span>下一页</span>
            <ChevronRight :size="13" aria-hidden="true" />
          </button>
        </div>
      </div>
    </GlassCard>

    <!-- 新增 / 编辑用户弹窗 -->
    <GlassDialog
      v-model="formDialogOpen"
      :title="editingUser ? `编辑用户 @${editingUser.userAccount}` : '管理员创建新用户'"
      :description="
        editingUser
          ? '支持调整昵称、头像 URL、个人简介以及授予 ADMIN 或切换 BAN 封禁状态。'
          : '新建账号默认初始密码为 12345678，且遵循规则不自动赠送 30 天自助注册体验会员。'
      "
      confirm-label="关闭"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
    >
      <div class="space-y-4 py-2">
        <GlassInput
          v-if="!editingUser"
          v-model="formAccount"
          name="adminCreateAccount"
          label="登录账号（至少 4 位）"
          placeholder="例如：candidate_2027"
          clearable
          required
          data-testid="admin-user-account-input"
        />

        <GlassInput
          v-model="formName"
          name="adminUserName"
          label="用户昵称"
          placeholder="例如：秋招候选人"
          clearable
          data-testid="admin-user-name-input"
        />

        <GlassInput
          v-model="formAvatar"
          name="adminUserAvatar"
          label="头像图片 URL（选填）"
          placeholder="https://example.com/avatar.png"
          clearable
        />

        <GlassInput
          v-if="editingUser"
          v-model="formProfile"
          name="adminUserProfile"
          label="个人简介"
          placeholder="求职方向与个人简介"
          clearable
        />

        <GlassSelect
          v-model="formRole"
          label="角色与访问权限"
          :options="roleEditOptions"
        />
      </div>

      <template #actions>
        <div class="flex justify-end gap-2">
          <GlassButton size="sm" @click="formDialogOpen = false">取消</GlassButton>
          <GlassButton
            size="sm"
            material="tinted"
            :disabled="savingUser"
            class="bg-[var(--is-accent-primary)] text-white"
            data-testid="admin-save-user-btn"
            @click="handleSaveUser"
          >
            {{ savingUser ? '提交中…' : '确认保存' }}
          </GlassButton>
        </div>
      </template>
    </GlassDialog>

    <!-- 危险删除弹窗（内嵌 GlassSlideToConfirm 滑动防误触确认） -->
    <GlassDialog
      v-model="deleteDialogOpen"
      alert
      title="危险操作：永久删除用户账号"
      :description="`即将删除用户「${deleteTarget?.userName || deleteTarget?.userAccount || ''}」（@${deleteTarget?.userAccount || ''}），请右滑下方安全轨完成确认。`"
      confirm-label="取消"
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
    >
      <div class="py-3">
        <GlassSlideToConfirm
          label="右滑到底确认永久删除该账号"
          pending-label="正在执行删除并记录审计日志…"
          success-label="账号已删除"
          error-label="删除失败，请重试"
          size="md"
          :reset-after="0"
          fill-class-name="bg-rose-600 text-white"
          :on-confirm="confirmSlideDeleteUser"
          :on-confirm-error="handleSlideDeleteError"
        />
      </div>
    </GlassDialog>
  </section>
</template>
