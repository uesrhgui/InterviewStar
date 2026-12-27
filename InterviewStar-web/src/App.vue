<script setup lang="ts">
import { GlassToaster } from '@thegw/liquidglass-vue'
import OpticalStage from '@/components/common/OpticalStage.vue'
import { useAppearanceStore } from '@/stores/appearance'

const appearance = useAppearanceStore()
</script>

<template>
  <OpticalStage :key="appearance.theme" />
  <div class="is-app-shell">
    <RouterView />
  </div>
  <GlassToaster
    side="top"
    align="end"
    title="系统通知"
    :gather="false"
    :tint="appearance.cardTint"
    :blur="appearance.cardBlur"
    :labels="{ less: '收起', clear: '清空' }"
  />
</template>
