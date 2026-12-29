<script setup lang="ts">
import { nextTick, watch } from 'vue'
import { GlassDialog, type GlassOptics } from '@thegw/liquidglass-vue'
import { syncIsolatedPopupControls, useAppearanceStore } from '@/stores/appearance'

withDefaults(
  defineProps<{
    title: string
    description?: string
    confirmLabel?: string
    cancelLabel?: string
    size?: 'md' | 'lg' | 'xl'
    dim?: number
    tint?: number
    blur?: number
    optics?: GlassOptics
    inline?: boolean
    modal?: boolean
    alert?: boolean
  }>(),
  {
    confirmLabel: '确定',
    size: 'md',
    modal: true,
    alert: false,
    inline: false,
  },
)

const open = defineModel<boolean>({ required: true })
const appearance = useAppearanceStore()

watch(
  open,
  async (isOpen) => {
    if (!isOpen) return
    await nextTick()
    syncIsolatedPopupControls()
    if (typeof requestAnimationFrame === 'function') {
      requestAnimationFrame(() => {
        syncIsolatedPopupControls()
      })
    }
  },
  { immediate: true },
)
</script>

<template>
  <GlassDialog
    v-model="open"
    :title="title"
    :description="description"
    :confirm-label="confirmLabel"
    :cancel-label="cancelLabel"
    :dim="dim"
    :tint="tint ?? appearance.dialogTint"
    :blur="blur ?? appearance.dialogBlur"
    :optics="optics ?? appearance.dialogOptics"
    :inline="inline"
    :modal="modal"
    :alert="alert"
  >
    <div
      v-if="$slots.default"
      data-glass-snapshot-root="isolated"
      :data-dialog-size="size"
      class="min-w-0"
    >
      <slot />
    </div>

    <template v-if="$slots.actions" #actions>
      <div data-glass-snapshot-root="isolated" class="min-w-0">
        <slot name="actions" />
      </div>
    </template>
  </GlassDialog>
</template>
