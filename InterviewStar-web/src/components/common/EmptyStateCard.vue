<script setup lang="ts">
import { GlassBadge, GlassButton, GlassCard } from '@thegw/liquidglass-vue'
import { Lock, Sparkles } from 'lucide-vue-next'
import { useAppearanceStore } from '@/stores/appearance'

withDefaults(
  defineProps<{
    title: string
    description?: string
    badge?: string
    locked?: boolean
    actionLabel?: string
  }>(),
  {
    description: '',
    badge: '',
    locked: false,
    actionLabel: '',
  },
)

const emit = defineEmits<{
  action: []
}>()

const appearance = useAppearanceStore()
</script>

<template>
  <GlassCard
    :tint="appearance.cardTint"
    :blur="appearance.cardBlur"
    class="relative mx-auto flex max-w-xl flex-col items-center gap-3.5 rounded-3xl p-8 text-center"
  >
    <GlassBadge
      v-if="badge"
      :text="badge"
      :speed="0.28"
      class="bg-[var(--is-accent-primary)] text-white"
    />

    <div
      class="grid size-12 place-items-center rounded-2xl border border-[var(--is-border-highlight)] bg-[var(--is-bg-elevated)] text-[var(--is-accent-primary)]"
    >
      <Lock v-if="locked" :size="22" aria-hidden="true" />
      <Sparkles v-else :size="22" aria-hidden="true" />
    </div>

    <div class="space-y-1.5">
      <h3 class="m-0 text-lg font-bold">{{ title }}</h3>
      <p v-if="description" class="m-0 text-sm text-[var(--is-text-secondary)]">
        {{ description }}
      </p>
    </div>

    <div v-if="actionLabel || $slots.actions" class="mt-1 flex flex-wrap justify-center gap-2.5">
      <slot name="actions">
        <GlassButton
          v-if="actionLabel"
          material="tinted"
          size="md"
          class="bg-[var(--is-accent-primary)] text-white"
          @click="emit('action')"
        >
          {{ actionLabel }}
        </GlassButton>
      </slot>
    </div>
  </GlassCard>
</template>
