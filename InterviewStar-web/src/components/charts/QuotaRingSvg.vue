<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    used: number
    limit: number
    unlimited?: boolean
    size?: number
  }>(),
  {
    unlimited: false,
    size: 112,
  },
)

const radius = 44
const circumference = 2 * Math.PI * radius

const ratio = computed(() => {
  if (props.unlimited) return 1
  if (props.limit <= 0) return 0
  return Math.min(1, Math.max(0, props.used / props.limit))
})

const dashOffset = computed(() => circumference * (1 - ratio.value))
const remaining = computed(() => (props.unlimited ? -1 : Math.max(0, props.limit - props.used)))
</script>

<template>
  <div class="relative inline-grid place-items-center" :style="{ width: `${size}px`, height: `${size}px` }">
    <svg
      :width="size"
      :height="size"
      viewBox="0 0 108 108"
      class="-rotate-90"
      role="img"
      :aria-label="unlimited ? '管理员不限次数' : `本月已用 ${used} 次，共 ${limit} 次`"
    >
      <defs>
        <linearGradient id="is-quota-ring-grad" x1="0%" y1="0%" x2="100%" y2="100%">
          <stop offset="0%" stop-color="var(--is-accent-primary)" />
          <stop offset="100%" stop-color="var(--is-accent-cyan)" />
        </linearGradient>
      </defs>
      <circle
        cx="54"
        cy="54"
        :r="radius"
        fill="none"
        stroke="var(--is-border-subtle)"
        stroke-width="9"
      />
      <circle
        cx="54"
        cy="54"
        :r="radius"
        fill="none"
        stroke="url(#is-quota-ring-grad)"
        stroke-width="9"
        stroke-linecap="round"
        :stroke-dasharray="circumference"
        :stroke-dashoffset="dashOffset"
        class="transition-[stroke-dashoffset] duration-500 ease-out"
      />
    </svg>

    <div class="absolute inset-0 flex flex-col items-center justify-center text-center">
      <strong class="font-display text-2xl font-extrabold leading-none tabular-nums">
        {{ unlimited ? '∞' : remaining }}
      </strong>
      <span class="mt-1 text-[11px] font-medium text-[var(--is-text-muted)]">
        {{ unlimited ? '不限次' : `剩余 / ${limit}` }}
      </span>
    </div>
  </div>
</template>
