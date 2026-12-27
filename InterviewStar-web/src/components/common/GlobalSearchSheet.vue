<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { GlassDialog, GlassSearch } from '@thegw/liquidglass-vue'
import { BookOpen, Compass, FileQuestion, Shield } from 'lucide-vue-next'
import { listBanks, searchAccessibleQuestions } from '@/api/questions'
import { useAuthStore } from '@/stores/auth'
import { useAppearanceStore } from '@/stores/appearance'

const open = defineModel<boolean>({ default: false })

const router = useRouter()
const auth = useAuthStore()
const appearance = useAppearanceStore()
const query = ref('')

const shortcutItems = computed(() => {
  const base = [
    { value: 'nav:/', label: '成长工作台', description: '今日打卡、面试额度与薄弱点总览' },
    { value: 'nav:/banks', label: '官方题库广场', description: '浏览与检索平台精选官方题库' },
    { value: 'nav:/my/banks', label: '我的私人题库', description: '管理个人题库与 AI 文档导入' },
    { value: 'nav:/interviews/new', label: '开启 AI 模拟面试', description: '上传 JD 与简历进入沉浸面试舱' },
    { value: 'nav:/interviews', label: '面试历史档案', description: '查看历史评分报告与导出 Markdown' },
    { value: 'nav:/membership', label: '会员权益中心', description: '查看月度面试额度与会员有效期' },
    { value: 'nav:/profile', label: '个人中心与签到热力图', description: '编辑资料、修改密码与年度打卡记录' },
  ]
  if (auth.isAdmin) {
    base.push(
      { value: 'nav:/admin/dashboard', label: '管理台 · 系统总览', description: '平台核心指标与近期审计动态' },
      { value: 'nav:/admin/banks', label: '管理台 · 官方题库运营', description: '维护官方题库、题目与会员专享标记' },
      { value: 'nav:/admin/users', label: '管理台 · 用户管理', description: '筛选、新增、编辑与管理系统用户' },
      { value: 'nav:/admin/audit-logs', label: '管理台 · 操作审计日志', description: '按动作、资源与日期追踪管理员操作' },
    )
  }
  return base
})

async function queryBanks(keyword: string, signal: AbortSignal) {
  const trimmed = keyword.trim()
  const [official, mine] = await Promise.all([
    listBanks('OFFICIAL', trimmed, 1, 6).catch(() => ({ records: [] })),
    auth.isAuthenticated ? listBanks('MINE', trimmed, 1, 4).catch(() => ({ records: [] })) : Promise.resolve({ records: [] }),
  ])
  signal.throwIfAborted()
  return [
    ...official.records.map((bank) => ({
      value: `bank:${bank.id}`,
      label: bank.title,
      description: `官方题库${bank.memberOnly ? ' · VIP' : ''}`,
    })),
    ...mine.records.map((bank) => ({
      value: `mybank:${bank.id}`,
      label: bank.title,
      description: '我的题库',
    })),
  ]
}

async function queryQuestions(keyword: string, signal: AbortSignal) {
  const trimmed = keyword.trim()
  if (!trimmed) return []
  const page = await searchAccessibleQuestions({
    current: 1,
    pageSize: 8,
    searchText: trimmed,
  }).catch(() => ({ records: [] }))
  signal.throwIfAborted()
  return page.records.map((q) => ({
    value: `question:${q.id}`,
    label: q.title,
    description: `${q.difficulty} · ${q.questionType}${q.memberOnly ? ' · VIP' : ''}`,
  }))
}

const layers = computed(() => {
  const list = [
    {
      value: 'pages',
      label: '页面导航',
      icon: Compass,
      items: shortcutItems.value,
    },
    {
      value: 'banks',
      label: '题库',
      icon: BookOpen,
      search: queryBanks,
    },
    {
      value: 'questions',
      label: '题目',
      icon: FileQuestion,
      search: queryQuestions,
    },
  ]
  if (auth.isAdmin) {
    list.push({
      value: 'admin',
      label: '管理后台',
      icon: Shield,
      items: shortcutItems.value.filter((item) => item.value.startsWith('nav:/admin')),
    })
  }
  return list
})

async function handleSelect(item: { value: string }) {
  open.value = false
  query.value = ''
  if (item.value.startsWith('nav:')) {
    await router.push(item.value.slice(4))
  } else if (item.value.startsWith('bank:')) {
    await router.push(`/banks/${item.value.slice(5)}`)
  } else if (item.value.startsWith('mybank:')) {
    await router.push(`/my/banks/${item.value.slice(7)}`)
  } else if (item.value.startsWith('question:')) {
    await router.push(`/practice/question/${item.value.slice(9)}`)
  }
}
</script>

<template>
  <GlassDialog
    v-model="open"
    title="全站液滴搜索"
    description="切换液滴分类，快速检索页面、题库或题目（按 Esc 关闭）"
    confirm-label="关闭"
    :tint="appearance.cardTint"
    :blur="appearance.cardBlur"
  >
    <div class="min-h-56 py-2">
      <GlassSearch
        v-model="query"
        label="全站搜索"
        placeholder="输入关键词，例如：Redis、并发、JVM、系统总览…"
        :layers="layers"
        empty="没有找到匹配项"
        :limit="8"
        :tint="appearance.barTint"
        :blur="appearance.barBlur"
        :on-action="handleSelect"
      />
    </div>
  </GlassDialog>
</template>
