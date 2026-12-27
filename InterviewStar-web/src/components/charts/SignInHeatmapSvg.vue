<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  year: number
  /** 后端 /user/get/sign_in 返回的当年第几天数组（1~366） */
  signedDays: number[]
}>()

function isLeapYear(year: number): boolean {
  return (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0
}

const totalDays = computed(() => (isLeapYear(props.year) ? 366 : 365))
const signedSet = computed(() => new Set(props.signedDays))

/** 后端 Redis Bitmap 一年内的连续打卡天数与总天数统计 */
const longestStreak = computed(() => {
  let maxStreak = 0
  let current = 0
  for (let d = 1; d <= totalDays.value; d++) {
    if (signedSet.value.has(d)) {
      current += 1
      if (current > maxStreak) maxStreak = current
    } else {
      current = 0
    }
  }
  return maxStreak
})

interface HeatmapCell {
  dayOfYear: number
  col: number
  row: number
  dateLabel: string
  signed: boolean
}

const cells = computed<HeatmapCell[]>(() => {
  const jan1 = new Date(props.year, 0, 1)
  const startOffset = jan1.getDay() // 0=周日 .. 6=周六
  const result: HeatmapCell[] = []

  for (let d = 1; d <= totalDays.value; d++) {
    const date = new Date(props.year, 0, d)
    const index = startOffset + (d - 1)
    const col = Math.floor(index / 7)
    const row = index % 7
    const month = String(date.getMonth() + 1).padStart(2, '0')
    const day = String(date.getDate()).padStart(2, '0')
    result.push({
      dayOfYear: d,
      col,
      row,
      dateLabel: `${props.year}-${month}-${day}`,
      signed: signedSet.value.has(d),
    })
  }
  return result
})

const totalCols = computed(() => {
  const last = cells.value[cells.value.length - 1]
  return last ? last.col + 1 : 53
})

const cellSize = 11
const gap = 3
const svgWidth = computed(() => totalCols.value * (cellSize + gap) + 8)
const svgHeight = 7 * (cellSize + gap) + 8
</script>

<template>
  <div class="space-y-3">
    <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-[var(--is-text-secondary)]">
      <span>
        {{ year }} 年累计打卡
        <strong class="mx-1 font-display text-sm text-[var(--is-accent-primary)] tabular-nums">
          {{ signedSet.size }}
        </strong>
        天 · 最长连续
        <strong class="mx-1 font-display text-sm text-[var(--is-accent-teal)] tabular-nums">
          {{ longestStreak }}
        </strong>
        天
      </span>
      <span class="inline-flex items-center gap-1.5 text-[11px] text-[var(--is-text-muted)]">
        <span class="inline-block size-2.5 rounded-[3px] bg-[var(--is-border-subtle)]" />
        未打卡
        <span class="ml-1 inline-block size-2.5 rounded-[3px] bg-[var(--is-accent-primary)]" />
        已打卡
      </span>
    </div>

    <div class="overflow-x-auto pb-1">
      <svg
        :width="svgWidth"
        :height="svgHeight"
        :viewBox="`0 0 ${svgWidth} ${svgHeight}`"
        role="img"
        :aria-label="`${year} 年每日刷题签到热力图，累计 ${signedSet.size} 天`"
      >
        <rect
          v-for="cell in cells"
          :key="cell.dayOfYear"
          :x="cell.col * (cellSize + gap) + 4"
          :y="cell.row * (cellSize + gap) + 4"
          :width="cellSize"
          :height="cellSize"
          rx="3"
          :fill="cell.signed ? 'var(--is-accent-primary)' : 'color-mix(in srgb, var(--is-text-primary) 9%, transparent)'"
          :fill-opacity="cell.signed ? 0.92 : 1"
        >
          <title>{{ cell.dateLabel }} · {{ cell.signed ? '已打卡' : '未打卡' }}</title>
        </rect>
      </svg>
    </div>
  </div>
</template>
