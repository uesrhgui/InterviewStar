<script setup lang="ts">
import { Sparkles } from 'lucide-vue-next'
import AppearancePopover from '@/components/common/AppearancePopover.vue'
</script>

<template>
  <div class="relative flex min-h-screen flex-col">
    <header class="mx-auto w-full max-w-6xl px-4 pt-4 sm:px-8">
      <div class="is-fixed-navbar flex h-14 items-center justify-between rounded-2xl px-4 sm:px-5">
        <div class="flex items-center gap-2.5">
          <span
            class="grid size-8 place-items-center rounded-xl bg-[var(--is-accent-primary)] text-white shadow-sm"
          >
            <Sparkles :size="16" aria-hidden="true" />
          </span>
          <div>
            <strong class="font-display text-base tracking-tight">InterviewStar</strong>
            <span class="ml-2 hidden text-xs text-[var(--is-text-muted)] sm:inline">
              面试星 · AI 面试与智能题库
            </span>
          </div>
        </div>

        <AppearancePopover />
      </div>
    </header>

    <main id="main-content" tabindex="-1" class="flex flex-1 items-center justify-center p-4 sm:p-8">
      <RouterView />
    </main>
  </div>
</template>
