<script setup lang="ts">
import { computed } from 'vue'

export interface ScorePoint {
  id: number
  label: string
  score: number
}

const props = defineProps<{
  points: ScorePoint[]
}>()

const width = 420
const height = 160
const padX = 24
const padY = 20

const coords = computed(() => {
  const list = props.points
  if (!list.length) return []
  const innerW = width - padX * 2
  const innerH = height - padY * 2
  return list.map((point, index) => {
    const x =
      list.length === 1 ? width / 2 : padX + (innerW * index) / (list.length - 1)
    const clamped = Math.max(0, Math.min(100, point.score))
    const y = padY + innerH * (1 - clamped / 100)
    return { ...point, x, y }
  })
})

const linePath = computed(() => {
  if (!coords.value.length) return ''
  return coords.value
    .map((pt, index) => `${index === 0 ? 'M' : 'L'} ${pt.x.toFixed(1)} ${pt.y.toFixed(1)}`)
    .join(' ')
})

const areaPath = computed(() => {
  if (coords.value.length < 2) return ''
  const first = coords.value[0]!
  const last = coords.value[coords.value.length - 1]!
  const baseY = height - padY
  return `${linePath.value} L ${last.x.toFixed(1)} ${baseY} L ${first.x.toFixed(1)} ${baseY} Z`
})
</script>

<template>
  <div v-if="coords.length" class="w-full">
    <svg
      :viewBox="`0 0 ${width} ${height}`"
      class="h-40 w-full overflow-visible"
      role="img"
      aria-label="近期模拟面试得分趋势图"
    >
      <defs>
        <linearGradient id="is-trend-fill" x1="0%" y1="0%" x2="0%" y2="100%">
          <stop offset="0%" stop-color="var(--is-accent-primary)" stop-opacity="0.32" />
          <stop offset="100%" stop-color="var(--is-accent-primary)" stop-opacity="0.02" />
        </linearGradient>
      </defs>

      <!-- 参考水平线（60/80/100） -->
      <g stroke="var(--is-border-subtle)" stroke-dasharray="3 4" stroke-width="1">
        <line :x1="padX" :y1="padY" :x2="width - padX" :y2="padY" />
        <line :x1="padX" :y1="padY + (height - padY * 2) * 0.4" :x2="width - padX" :y2="padY + (height - padY * 2) * 0.4" />
        <line :x1="padX" :y1="height - padY" :x2="width - padX" :y2="height - padY" />
      </g>

      <path v-if="areaPath" :d="areaPath" fill="url(#is-trend-fill)" />
      <path
        v-if="coords.length > 1"
        :d="linePath"
        fill="none"
        stroke="var(--is-accent-primary)"
        stroke-width="2.5"
        stroke-linecap="round"
        stroke-linejoin="round"
      />

      <g v-for="pt in coords" :key="pt.id">
        <circle
          :cx="pt.x"
          :cy="pt.y"
          r="5"
          fill="var(--is-bg-base)"
          stroke="var(--is-accent-primary)"
          stroke-width="2.5"
        />
        <text
          :x="pt.x"
          :y="pt.y - 10"
          text-anchor="middle"
          class="fill-[var(--is-text-primary)] text-[11px] font-bold tabular-nums"
        >
          {{ Math.round(pt.score) }}
        </text>
        <text
          :x="pt.x"
          :y="height - 2"
          text-anchor="middle"
          class="fill-[var(--is-text-muted)] text-[10px]"
        >
          {{ pt.label }}
        </text>
      </g>
    </svg>
  </div>
  <p v-else class="m-0 py-8 text-center text-xs text-[var(--is-text-muted)]">
    完成首场 AI 模拟面试后，这里将自动绘制你的历次综合得分趋势曲线。
  </p>
</template>
