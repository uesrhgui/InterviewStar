<script setup lang="ts">
import { GlassToaster } from '@thegw/liquidglass-vue'
import OpticalStage from '@/components/common/OpticalStage.vue'
import { useAppearanceStore } from '@/stores/appearance'

const appearance = useAppearanceStore()
</script>

<template>
  <a
    href="#main-content"
    class="is-skip-link"
    data-testid="skip-to-main"
  >
    跳转到主要内容
  </a>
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
