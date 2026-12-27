<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { GlassBadge, GlassButton, GlassCard } from '@thegw/liquidglass-vue'
import { Compass, Layers } from 'lucide-vue-next'
import { useAppearanceStore } from '@/stores/appearance'

const route = useRoute()
const router = useRouter()
const appearance = useAppearanceStore()

const title = computed(() => String(route.meta.title || '模块筹备中'))
const phase = computed(() => String(route.meta.phase || 'F2–F6'))
const summary = computed(
  () =>
    String(
      route.meta.summary ||
        '当前路由与液态玻璃壳层已在 F1 就绪，具体业务视图将在对应阶段按计划接入。',
    ),
)
</script>

<template>
  <section class="mx-auto max-w-3xl py-6">
    <GlassCard
      :tint="appearance.cardTint"
      :blur="appearance.cardBlur"
      class="space-y-5 rounded-3xl p-6 sm:p-9"
    >
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex items-center gap-3">
          <span
            class="grid size-11 place-items-center rounded-2xl bg-[color-mix(in_srgb,var(--is-accent-primary)_14%,transparent)] text-[var(--is-accent-primary)]"
          >
            <Layers :size="21" aria-hidden="true" />
          </span>
          <div>
            <h1 class="m-0 text-xl font-bold">{{ title }}</h1>
            <p class="m-0 text-xs text-[var(--is-text-muted)]">路径：{{ route.fullPath }}</p>
          </div>
        </div>
        <GlassBadge :text="`计划阶段 · ${phase}`" :speed="0.26" class="bg-[var(--is-accent-primary)] text-white" />
      </div>

      <p class="m-0 text-sm leading-relaxed text-[var(--is-text-secondary)]">
        {{ summary }}
      </p>

      <div class="flex flex-wrap gap-2.5 pt-1">
        <GlassButton
          v-if="route.path !== '/'"
          size="md"
          icon-position="start"
          @click="router.push('/')"
        >
          <template #icon><Compass :size="15" aria-hidden="true" /></template>
          前往成长工作台
        </GlassButton>
        <GlassButton
          v-if="route.path !== '/banks'"
          size="md"
          @click="router.push('/banks')"
        >
          浏览题库广场
        </GlassButton>
      </div>
    </GlassCard>
  </section>
</template>
