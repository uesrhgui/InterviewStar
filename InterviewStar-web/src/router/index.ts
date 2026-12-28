import {
  createRouter,
  createWebHistory,
  type Router,
  type RouterHistory,
  type RouteRecordRaw,
} from 'vue-router'
import AuthLayout from '@/layouts/AuthLayout.vue'
import MainLayout from '@/layouts/MainLayout.vue'
import AdminLayout from '@/layouts/AdminLayout.vue'
import LoginView from '@/views/auth/LoginView.vue'
import DashboardView from '@/views/dashboard/DashboardView.vue'
import ProfileView from '@/views/profile/ProfileView.vue'
import BanksView from '@/views/banks/BanksView.vue'
import BankDetailView from '@/views/banks/BankDetailView.vue'
import PracticeView from '@/views/practice/PracticeView.vue'
import InterviewSetupView from '@/views/interview/InterviewSetupView.vue'
import InterviewRoomView from '@/views/interview/InterviewRoomView.vue'
import StagePlaceholderView from '@/views/common/StagePlaceholderView.vue'
import { useAuthStore } from '@/stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    phase?: string
    summary?: string
    public?: boolean
    requiresAdmin?: boolean
    immersive?: boolean
  }
}

export const appRoutes: RouteRecordRaw[] = [
  {
    path: '/login',
    component: AuthLayout,
    children: [
      {
        path: '',
        name: 'login',
        component: LoginView,
        meta: {
          title: '登录与注册舞台',
          phase: 'F2',
          public: true,
        },
      },
    ],
  },
  {
    path: '/',
    component: MainLayout,
    children: [
      {
        path: '',
        name: 'dashboard',
        component: DashboardView,
        meta: {
          title: '求职成长工作台',
          phase: 'F2',
        },
      },
      {
        path: 'banks',
        name: 'banks',
        component: BanksView,
        meta: {
          title: '官方题库广场',
          phase: 'F3',
        },
      },
      {
        path: 'my/banks',
        name: 'my-banks',
        component: BanksView,
        meta: {
          title: '我的私人题库',
          phase: 'F3',
        },
      },
      {
        path: 'banks/:id',
        name: 'bank-detail',
        component: BankDetailView,
        meta: {
          title: '题库详情',
          phase: 'F3',
        },
      },
      {
        path: 'my/banks/:id',
        name: 'my-bank-detail',
        component: BankDetailView,
        meta: {
          title: '个人题库详情',
          phase: 'F3',
        },
      },
      {
        path: 'practice/question/:id',
        name: 'practice-question',
        component: PracticeView,
        meta: {
          title: '沉浸刷题模式',
          phase: 'F3',
          immersive: true,
        },
      },
      {
        path: 'interviews/new',
        name: 'interview-setup',
        component: InterviewSetupView,
        meta: {
          title: 'AI 面试筹备舱',
          phase: 'F4',
        },
      },
      {
        path: 'interviews/:id',
        name: 'interview-room',
        component: InterviewRoomView,
        meta: {
          title: 'AI 沉浸式面试舱',
          phase: 'F4',
          immersive: true,
        },
      },
      {
        path: 'interviews',
        name: 'interview-history',
        component: StagePlaceholderView,
        meta: {
          title: '面试历史档案',
          phase: 'F5',
          summary: '时间轴分组、GlassDateReel 日期筛选、左滑导出 Markdown 与删除。',
        },
      },
      {
        path: 'interviews/:id/report',
        name: 'interview-report',
        component: StagePlaceholderView,
        meta: {
          title: '深度评估报告',
          phase: 'F5',
          summary: '综合定级、SVG 六维能力雷达图、优势短板、逐题复盘与个性化复习计划。',
        },
      },
      {
        path: 'membership',
        name: 'membership',
        component: StagePlaceholderView,
        meta: {
          title: '会员权益中心',
          phase: 'F5',
          summary: '会员有效期、月度面试额度、权益对比与滑动确认模拟支付。',
        },
      },
      {
        path: 'profile',
        name: 'profile',
        component: ProfileView,
        meta: {
          title: '个人成长档案',
          phase: 'F2',
        },
      },
    ],
  },
  {
    path: '/admin',
    component: AdminLayout,
    meta: { requiresAdmin: true },
    children: [
      {
        path: '',
        redirect: '/admin/dashboard',
      },
      {
        path: 'dashboard',
        name: 'admin-dashboard',
        component: StagePlaceholderView,
        meta: {
          title: '系统总览大屏',
          phase: 'F6',
          requiresAdmin: true,
          summary: '用户、内容、面试、会员、导入与审计六大指标域实时聚合看板。',
        },
      },
      {
        path: 'banks',
        name: 'admin-banks',
        component: StagePlaceholderView,
        meta: {
          title: '官方题库与题目运营',
          phase: 'F6',
          requiresAdmin: true,
          summary: '官方题库 CRUD、VIP 专享标记、题目批量维护与 AI 导入监控。',
        },
      },
      {
        path: 'questions',
        redirect: '/admin/banks',
      },
      {
        path: 'users',
        name: 'admin-users',
        component: StagePlaceholderView,
        meta: {
          title: '用户管理台',
          phase: 'F6',
          requiresAdmin: true,
          summary: '多条件筛选、分页查询、角色授权、新增与编辑用户。',
        },
      },
      {
        path: 'audit-logs',
        name: 'admin-audit-logs',
        component: StagePlaceholderView,
        meta: {
          title: '操作审计日志',
          phase: 'F6',
          requiresAdmin: true,
          summary: '多维检索管理员写操作、日期滚轮筛选与 TraceId 详情抽屉。',
        },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/',
  },
]

export function createAppRouter(history: RouterHistory = createWebHistory()): Router {
  const router = createRouter({
    history,
    routes: appRoutes,
    scrollBehavior(_to, _from, savedPosition) {
      return savedPosition ?? { top: 0 }
    },
  })

  router.beforeEach(async (to) => {
    const auth = useAuthStore()
    const isPublic = Boolean(to.meta.public)

    if (!auth.isAuthenticated) {
      if (isPublic) return true
      return {
        path: '/login',
        query: to.fullPath && to.fullPath !== '/' ? { redirect: to.fullPath } : undefined,
      }
    }

    if (to.path === '/login') {
      const redirect = typeof to.query.redirect === 'string' ? to.query.redirect : '/'
      return redirect.startsWith('/') ? redirect : '/'
    }

    if (!auth.user) {
      await auth.hydrateUser()
    }

    if (to.matched.some((record) => record.meta.requiresAdmin)) {
      if (!auth.user) {
        await auth.hydrateUser(true)
      }
      if (!auth.isAdmin) {
        return { path: '/' }
      }
    }

    return true
  })

  router.afterEach((to) => {
    if (typeof document !== 'undefined') {
      const pageTitle = to.meta.title ? `${to.meta.title} · InterviewStar 面试星` : 'InterviewStar 面试星'
      document.title = pageTitle
    }
  })

  return router
}

export const router = createAppRouter()
