<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { GlassBadge, GlassButton, GlassDialog, toast } from '@thegw/liquidglass-vue'
import { AlertCircle, CheckCircle2, FileUp, Loader2, UploadCloud } from 'lucide-vue-next'
import { ApiError } from '@/api/client'
import { getImportTask, uploadQuestions } from '@/api/questions'
import type { ImportTask } from '@/api/types'
import { useAppearanceStore } from '@/stores/appearance'

const open = defineModel<boolean>({ default: false })

const props = defineProps<{
  bankId: number
  bankTitle: string
}>()

const emit = defineEmits<{
  completed: [task: ImportTask]
}>()

const appearance = useAppearanceStore()

const ALLOWED_EXTS = ['.pdf', '.docx', '.md', '.markdown', '.txt']
const MAX_FILE_BYTES = 32 * 1024 * 1024
const TERMINAL_STATUSES = new Set(['SUCCESS', 'PARTIAL_SUCCESS', 'FAILED'])

const fileInputRef = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)
const uploading = ref(false)
const errorMessage = ref('')
const task = ref<ImportTask | null>(null)
let pollTimer: number | undefined

const steps = [
  { key: 'PENDING', label: '创建任务' },
  { key: 'EXTRACTING', label: '提取文本' },
  { key: 'PARSING', label: 'AI 结构化解析' },
  { key: 'PERSISTING', label: '落库与写索引' },
  { key: 'SUCCESS', label: '导入完成' },
] as const

const currentStepIndex = computed(() => {
  const status = task.value?.status
  if (!status) return -1
  if (status === 'SUCCESS' || status === 'PARTIAL_SUCCESS') return 4
  if (status === 'FAILED') return 2
  const idx = steps.findIndex((s) => s.key === status)
  return idx >= 0 ? idx : 1
})

const parsedWarnings = computed<string[]>(() => {
  const raw = task.value?.warningsJson
  if (!raw) return []
  try {
    const parsed = JSON.parse(raw) as unknown
    if (Array.isArray(parsed)) return parsed.map((item) => String(item))
    return [raw]
  } catch {
    return [raw]
  }
})

const isRunning = computed(
  () => uploading.value || (Boolean(task.value) && !TERMINAL_STATUSES.has(task.value!.status)),
)

function stopPolling() {
  if (pollTimer !== undefined) {
    window.clearTimeout(pollTimer)
    pollTimer = undefined
  }
}

function resetState() {
  stopPolling()
  selectedFile.value = null
  uploading.value = false
  errorMessage.value = ''
  task.value = null
  if (fileInputRef.value) fileInputRef.value.value = ''
}

function validateFile(file: File): string {
  const lower = file.name.toLowerCase()
  const okExt = ALLOWED_EXTS.some((ext) => lower.endsWith(ext))
  if (!okExt) {
    return `仅支持 PDF、DOCX、MD、Markdown、TXT 格式（当前文件：${file.name}）`
  }
  if (file.size > MAX_FILE_BYTES) {
    return '单个文件大小不能超过 32MB'
  }
  return ''
}

function handleFileChange(event: Event) {
  errorMessage.value = ''
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  if (!file) return
  const err = validateFile(file)
  if (err) {
    errorMessage.value = err
    selectedFile.value = null
    return
  }
  selectedFile.value = file
}

async function pollTask(taskId: number) {
  stopPolling()
  try {
    const latest = await getImportTask(taskId)
    task.value = latest
    if (TERMINAL_STATUSES.has(latest.status)) {
      if (latest.status === 'SUCCESS' || latest.status === 'PARTIAL_SUCCESS') {
        toast({
          title: latest.status === 'SUCCESS' ? '题库文档导入成功' : '文档部分题目导入成功',
          description: `成功落库 ${latest.successCount ?? 0} 题，失败 ${latest.failedCount ?? 0} 题。`,
          type: latest.status === 'SUCCESS' ? 'success' : 'warning',
        })
        emit('completed', latest)
      } else {
        errorMessage.value = latest.errorSummary || '导入任务执行失败，请检查文档格式后重试'
      }
      return
    }
    pollTimer = window.setTimeout(() => {
      void pollTask(taskId)
    }, 1500)
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '轮询导入状态失败'
  }
}

async function handleStartImport() {
  if (!selectedFile.value || isRunning.value) return
  errorMessage.value = ''
  uploading.value = true
  try {
    const created = await uploadQuestions(props.bankId, selectedFile.value)
    task.value = created
    if (TERMINAL_STATUSES.has(created.status)) {
      if (created.status !== 'FAILED') emit('completed', created)
    } else {
      pollTimer = window.setTimeout(() => {
        void pollTask(created.id)
      }, 1200)
    }
  } catch (error) {
    const msg = error instanceof ApiError ? error.message : '文件上传失败，请稍后重试'
    errorMessage.value = msg
    toast({ title: '上传失败', description: msg, type: 'error' })
  } finally {
    uploading.value = false
  }
}

watch(open, (visible) => {
  if (!visible) stopPolling()
})

onUnmounted(() => {
  stopPolling()
})
</script>

<template>
  <GlassDialog
    v-model="open"
    :title="`AI 文档导入 · ${bankTitle}`"
    description="上传 PDF / DOCX / Markdown / TXT 文档，AI 自动提取并落库结构化题目（单文件 ≤ 32MB，缺答案不伪造）。"
    confirm-label="关闭"
    :tint="appearance.cardTint"
    :blur="appearance.cardBlur"
  >
    <div class="space-y-4 py-2">
      <!-- 文件选择区 -->
      <div
        class="flex flex-col items-center justify-center gap-2.5 rounded-2xl border border-dashed border-[var(--is-border-subtle)] bg-[var(--is-surface-paper)] p-5 text-center"
      >
        <UploadCloud :size="26" class="text-[var(--is-accent-primary)]" aria-hidden="true" />
        <div class="space-y-0.5">
          <p class="m-0 text-sm font-semibold">
            {{ selectedFile ? selectedFile.name : '选择要解析的面经或题库文档' }}
          </p>
          <p class="m-0 text-xs text-[var(--is-text-muted)]">
            {{
              selectedFile
                ? `${(selectedFile.size / 1024).toFixed(1)} KB · 已通过格式校验`
                : '支持 .pdf / .docx / .md / .txt，自动携带幂等键防重复导入'
            }}
          </p>
        </div>
        <input
          ref="fileInputRef"
          type="file"
          accept=".pdf,.docx,.md,.markdown,.txt"
          class="sr-only"
          data-testid="import-file-input"
          @change="handleFileChange"
        />
        <GlassButton
          size="sm"
          icon-position="start"
          :disabled="isRunning"
          @click="fileInputRef?.click()"
        >
          <template #icon><FileUp :size="14" aria-hidden="true" /></template>
          {{ selectedFile ? '重新选择文件' : '浏览本地文件' }}
        </GlassButton>
      </div>

      <!-- 状态进度管线 -->
      <div
        v-if="task"
        class="space-y-3 rounded-2xl border border-[var(--is-border-subtle)] bg-[var(--is-bg-elevated)] p-4"
        data-testid="import-task-panel"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2 text-xs font-semibold">
            <Loader2 v-if="isRunning" :size="14" class="animate-spin text-[var(--is-accent-primary)]" aria-hidden="true" />
            <CheckCircle2
              v-else-if="task.status === 'SUCCESS' || task.status === 'PARTIAL_SUCCESS'"
              :size="14"
              class="text-[var(--is-accent-success)]"
              aria-hidden="true"
            />
            <AlertCircle v-else :size="14" class="text-[var(--is-accent-danger)]" aria-hidden="true" />
            <span>任务 #{{ task.id }} · {{ task.status }}</span>
          </div>
          <GlassBadge
            :text="`成功 ${task.successCount ?? 0} / 总计 ${task.totalCount ?? 0}`"
            :speed="0.25"
            class="bg-[var(--is-accent-primary)] text-white"
          />
        </div>

        <div class="grid grid-cols-5 gap-1.5">
          <div
            v-for="(step, idx) in steps"
            :key="step.key"
            class="rounded-xl px-2 py-1.5 text-center text-[11px] font-medium"
            :class="
              idx <= currentStepIndex
                ? 'bg-[color-mix(in_srgb,var(--is-accent-primary)_16%,transparent)] text-[var(--is-accent-primary)]'
                : 'bg-[color-mix(in_srgb,var(--is-text-primary)_5%,transparent)] text-[var(--is-text-muted)]'
            "
          >
            {{ step.label }}
          </div>
        </div>

        <div v-if="parsedWarnings.length" class="space-y-1 rounded-xl bg-amber-500/10 p-2.5 text-xs text-amber-700 dark:text-amber-300">
          <div class="font-semibold">非致命提示：</div>
          <ul class="m-0 list-disc pl-4">
            <li v-for="(warn, idx) in parsedWarnings" :key="idx">{{ warn }}</li>
          </ul>
        </div>
      </div>

      <p
        v-if="errorMessage"
        role="alert"
        class="m-0 rounded-xl bg-rose-500/10 px-3 py-2 text-xs text-rose-600 dark:text-rose-300"
      >
        {{ errorMessage }}
      </p>
    </div>

    <template #actions>
      <div class="flex justify-end gap-2">
        <GlassButton size="sm" @click="resetState(); open = false">关闭</GlassButton>
        <GlassButton
          size="sm"
          material="tinted"
          :disabled="!selectedFile || isRunning"
          class="bg-[var(--is-accent-primary)] text-white"
          data-testid="start-import-btn"
          @click="handleStartImport"
        >
          {{ isRunning ? '解析导入中…' : '开始 AI 导入' }}
        </GlassButton>
      </div>
    </template>
  </GlassDialog>
</template>
