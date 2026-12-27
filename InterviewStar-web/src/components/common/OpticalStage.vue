<script setup lang="ts">
import { useAppearanceStore } from '@/stores/appearance'

const appearance = useAppearanceStore()
</script>

<template>
  <div
    class="is-optical-stage"
    aria-hidden="true"
    :data-stage-theme="appearance.theme"
    :data-stage-finish="appearance.finish"
  >
    <span class="is-optical-ribbon is-optical-ribbon--one" />
    <span class="is-optical-ribbon is-optical-ribbon--two" />
    <div class="is-optical-grid" />
  </div>
</template>
