import { beforeEach, describe, expect, it } from 'vitest'
import { defineComponent } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import AppDialog from '@/components/common/AppDialog.vue'
import { syncIsolatedPopupControls, useAppearanceStore } from '@/stores/appearance'

describe('stores/appearance', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  it('同步明暗主题、玻璃材质与动效属性到 html 根节点并持久化', async () => {
    const store = useAppearanceStore()

    expect(store.theme).toBe('light')
    expect(store.finish).toBe('hybrid')
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(document.documentElement.classList.contains('dark')).toBe(false)

    store.toggleTheme()
    store.setFinish('clear')
    store.setReducedMotion(true)

    expect(store.isDark).toBe(true)
    expect(store.cardBlur).toBe(2)
    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(document.documentElement.dataset.finish).toBe('clear')
    expect(document.documentElement.dataset.reducedMotion).toBe('true')
    expect(document.documentElement.classList.contains('dark')).toBe(true)

    const saved = JSON.parse(localStorage.getItem('is_appearance_v1') || '{}')
    expect(saved).toMatchObject({
      theme: 'dark',
      finish: 'clear',
      reducedMotion: true,
    })
  })

  it('切换明暗主题时主动向全部 data-glass-host 派发 glass-refresh 快照刷新事件', () => {
    const host = document.createElement('div')
    host.setAttribute('data-glass-host', '')
    document.body.appendChild(host)

    let refreshCount = 0
    host.addEventListener('glass-refresh', () => {
      refreshCount += 1
    })

    const store = useAppearanceStore()
    store.toggleTheme()

    expect(refreshCount).toBeGreaterThanOrEqual(1)
    host.remove()
  })

  it('AppDialog 为弹窗内容启用 isolated 快照根并为内部下拉触发器自动注入 data-glass-fill 不透底属性', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const store = useAppearanceStore()
    store.setFinish('clear')

    // 即使全局选择清透液态（clear），弹窗本身也固定使用不透字高雾化参数
    expect(store.dialogTint).toBeGreaterThanOrEqual(0.95)
    expect(store.dialogOptics.refraction).toBe(0)

    const GlassDialogStub = defineComponent({
      props: ['modelValue', 'title', 'tint', 'blur'],
      template: '<div v-if="modelValue" data-testid="dialog-stub"><slot /><slot name="actions" /></div>',
    })

    const wrapper = mount(AppDialog, {
      attachTo: document.body,
      props: { modelValue: true, title: '编辑题目' },
      slots: {
        default: '<button type="button" role="combobox" data-glass-host data-testid="popup-select">中等</button>',
        actions: '<button type="button" data-glass-host data-testid="popup-cancel">取消</button>',
      },
      global: {
        plugins: [pinia],
        stubs: { GlassDialog: GlassDialogStub },
      },
    })

    await flushPromises()
    syncIsolatedPopupControls()

    const roots = wrapper.findAll('[data-glass-snapshot-root="isolated"]')
    expect(roots).toHaveLength(2)

    const selectEl = wrapper.get('[data-testid="popup-select"]').element as HTMLElement
    expect('glassFill' in selectEl.dataset).toBe(true)

    wrapper.unmount()
  })
})
