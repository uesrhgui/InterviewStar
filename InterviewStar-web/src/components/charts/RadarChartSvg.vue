<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    dimensions?: Record<string, number> | null
    size?: number
  }>(),
  {
    dimensions: null,
    size: 300,
  },
)

interface DimensionEntry {
  key: string
  score: number
}

const entries = computed<DimensionEntry[]>(() => {
  if (!props.dimensions || typeof props.dimensions !== 'object') return []
  return Object.entries(props.dimensions)
    .map(([key, raw]) => ({
      key,
      score: Math.max(0, Math.min(100, Number(raw) || 0)),
    }))
    .filter((item) => Boolean(item.key))
})

const isPolygonReady = computed(() => entries.value.length >= 3)

const center = computed(() => props.size / 2)
const maxRadius = computed(() => props.size * 0.31)
const rings = [0.25, 0.5, 0.75, 1] as const

function polarPoint(index: number, total: number, ratio: number): { x: number; y: number } {
  const angle = -Math.PI / 2 + (index * 2 * Math.PI) / total
  const r = maxRadius.value * ratio
  return {
    x: Number((center.value + r * Math.cos(angle)).toFixed(2)),
    y: Number((center.value + r * Math.sin(angle)).toFixed(2)),
  }
}

const ringPolygons = computed(() => {
  const total = entries.value.length
  if (total < 3) return []
  return rings.map((ratio) => {
    const pts = entries.value.map((_, i) => {
      const p = polarPoint(i, total, ratio)
      return `${p.x},${p.y}`
    })
    return pts.join(' ')
  })
})

const axisLines = computed(() => {
  const total = entries.value.length
  if (total < 3) return []
  return entries.value.map((item, i) => {
    const outer = polarPoint(i, total, 1)
    const labelPt = polarPoint(i, total, 1.27)
    const dx = outer.x - center.value
    const anchor: 'start' | 'middle' | 'end' =
      Math.abs(dx) < 10 ? 'middle' : dx > 0 ? 'start' : 'end'
    return {
      key: item.key,
      score: Math.round(item.score * 10) / 10,
      x2: outer.x,
      y2: outer.y,
      lx: labelPt.x,
      ly: labelPt.y,
      anchor,
    }
  })
})

const valuePoints = computed(() => {
  const total = entries.value.length
  if (total < 3) return []
  return entries.value.map((item, i) => ({
    ...item,
    ...polarPoint(i, total, item.score / 100),
  }))
})

const valuePolygon = computed(() =>
  valuePoints.value.map((p) => `${p.x},${p.y}`).join(' '),
)
</script>

<template>
  <div class="w-full" data-testid="radar-chart">
    <!-- >= 3 个维度：渲染正多边形 SVG 能力雷达图 -->
    <div v-if="isPolygonReady" class="flex flex-col items-center">
      <svg
        :viewBox="`0 0 ${size} ${size}`"
        class="mx-auto h-auto w-full max-w-[320px] overflow-visible select-none"
        role="img"
        aria-label="面试多维能力评估雷达图"
      >
        <!-- 同心刻度多边形网格 -->
        <polygon
          v-for="(pts, idx) in ringPolygons"
          :key="`ring-${idx}`"
          :points="pts"
          fill="none"
          stroke="currentColor"
          class="text-[var(--is-border-subtle)]"
          :stroke-width="idx === ringPolygons.length - 1 ? 1.4 : 1"
          :stroke-dasharray="idx === ringPolygons.length - 1 ? undefined : '3 3'"
        />

        <!-- 辐射轴线 -->
        <line
          v-for="axis in axisLines"
          :key="`axis-${axis.key}`"
          :x1="center"
          :y1="center"
          :x2="axis.x2"
          :y2="axis.y2"
          stroke="currentColor"
          class="text-[var(--is-border-subtle)]"
          stroke-width="1"
        />

        <!-- 候选人得分多边形区域 -->
        <polygon
          :points="valuePolygon"
          fill="color-mix(in srgb, var(--is-accent-primary) 22%, transparent)"
          stroke="var(--is-accent-primary)"
          stroke-width="2.2"
          stroke-linejoin="round"
        />

        <!-- 顶点圆点 -->
        <circle
          v-for="pt in valuePoints"
          :key="`dot-${pt.key}`"
          :cx="pt.x"
          :cy="pt.y"
          r="4"
          fill="var(--is-accent-primary)"
          stroke="#ffffff"
          stroke-width="1.5"
        >
          <title>{{ pt.key }}：{{ pt.score }} 分</title>
        </circle>

        <!-- 外圈维度名称与分值标注 -->
        <g v-for="axis in axisLines" :key="`lbl-${axis.key}`">
          <text
            :x="axis.lx"
            :y="axis.ly - 5"
            :text-anchor="axis.anchor"
            class="fill-[var(--is-text-primary)] text-[11px] font-semibold"
          >
            {{ axis.key }}
          </text>
          <text
            :x="axis.lx"
            :y="axis.ly + 10"
            :text-anchor="axis.anchor"
            class="fill-[var(--is-accent-primary)] font-mono text-[11px] font-bold"
          >
            {{ axis.score }}
          </text>
        </g>
      </svg>
    </div>

    <!-- 1~2 个维度时的水平条形降级展示 -->
    <div v-else-if="entries.length > 0" class="space-y-3 py-2">
      <div v-for="item in entries" :key="item.key" class="space-y-1 text-xs">
        <div class="flex items-center justify-between font-semibold">
          <span>{{ item.key }}</span>
          <span class="font-mono text-[var(--is-accent-primary)]">{{ item.score }} 分</span>
        </div>
        <div class="h-2 overflow-hidden rounded-full bg-[color-mix(in_srgb,var(--is-text-primary)_10%,transparent)]">
          <div
            class="h-full rounded-full bg-[var(--is-accent-primary)]"
            :style="{ width: `${item.score}%` }"
          />
        </div>
      </div>
    </div>

    <!-- 无维度数据 -->
    <div
      v-else
      class="rounded-2xl border border-dashed border-[var(--is-border-subtle)] px-4 py-8 text-center text-xs text-[var(--is-text-muted)]"
    >
      暂无分维度量化评分数据
    </div>
  </div>
</template>
