# InterviewStar Web · 面试星前端（Vue 3 + LiquidGlass-Vue）

**InterviewStar（面试星）** AI 模拟面试与智能题库平台前端工程，基于 **Vue 3.5 + TypeScript 5.8 + Vite 6 + Pinia 3 + Vue Router 4 + Tailwind CSS v4 + `@thegw/liquidglass-vue@0.7.4`** 全量重构。

视觉交互采用「日光晨雾 / 星夜极光」双模光学舞台与液态玻璃设计体系，支持 `sweepPage` 光学波浪转场、三种玻璃材质预设（智能混合 / 清透液态 / 柔雾磨砂）、键盘无障碍地标跳转、无 WebGL2 / 无 `backdrop-filter` CSS 回退及 `prefers-reduced-motion` 减弱动效保护。

---

## 1. 技术栈与核心依赖

| 领域 | 选型 | 说明 |
|---|---|---|
| 核心框架 | `vue@^3.5` + `typescript@~5.8` + `vite@^6.2` | `<script setup lang="ts">` 组合式 API 与严格类型检查 |
| 光学组件库 | `@thegw/liquidglass-vue@^0.7.4` | WebGL2 液态玻璃卡片、粒子思考球、`sweepPage` 扫幕过渡、滑动确认、抽屉与日期滚轮 |
| 状态与路由 | `pinia@^3.0` + `vue-router@^4.5` | 认证态、光学外观、面试实时状态机、本地练习持久化与认证 / `ADMIN` 角色守卫 |
| 样式与图标 | `tailwindcss@^4.1` + `lucide-vue-next` | 双色语义令牌（`tokens.css`）与高对比度纸感长文阅读区 |
| Markdown 与安全 | `markdown-it` + `highlight.js` + `dompurify` | 按需注册 12 种高频编程语言代码高亮，全量经 `DOMPurify` 消毒拦截 XSS |
| 自动化测试 | `vitest` + `@vue/test-utils` + `jsdom` | `11` 个测试文件共 **`41`** 项单元与页面集成测试 |

---

## 2. 快速启动与构建验收

前端开发服务器默认监听 `http://localhost:5173`，自动将 `/api`（HTTP）与 `/ws`（WebSocket）代理至后端微服务网关 `http://localhost:9090`。

```bash
# 1. 安装依赖
npm install

# 2. 启动本地开发服务器（http://localhost:5173）
npm run dev

# 3. TypeScript + Vue 模板严格类型检查（vue-tsc -b）
npm run type-check

# 4. 运行全量自动化测试（Vitest）
npm run test

# 5. 生产分包构建（输出至 dist/）
npm run build
```

---

## 3. 全站路由与功能全景（17 条业务路由）

### C 端候选人工作区（`AuthLayout` / `MainLayout`）

| 路由路径 | 视图组件 | 核心能力 |
|---|---|---|
| `/login` | `views/auth/LoginView.vue` | 登录 / 自助注册（赠 30 天 VIP 体验）、`GlassThinkingOrbs` 5 态交互预览、能力轮播、登录成功 `sweepPage` 扫幕进场 |
| `/` | `views/dashboard/DashboardView.vue` | Bento 成长工作台：当月 AI 面试配额环、得分趋势 SVG 曲线、近 30 天薄弱点预警、冲刺目标设定、官方精选推荐 |
| `/banks` | `views/banks/BanksView.vue` | 官方题库广场（支持关键词检索与免费 / VIP 专享筛选） |
| `/my/banks` | `views/banks/BanksView.vue` | 我的私人题库 CRUD、`GlassSwipeList` 左滑液态操作、AI 文档导入向导（5 步轮询）、本地收藏夹与错题本 |
| `/banks/:id`、`/my/banks/:id` | `views/banks/BankDetailView.vue` | 题库详情、`40301` VIP 专享折射解锁引导卡、题型/难度/掌握度筛选、顺序与随机刷题、个人题目 CRUD |
| `/practice/question/:id` | `views/practice/PracticeView.vue` | 沉浸刷题模式：`GlassAccordion` 防剧透参考解析、`← / → / Space` 快捷键、掌握度/收藏/错题/Markdown 笔记、AI 思路提示抽屉、番茄专注钟 |
| `/interviews/new` | `views/interview/InterviewSetupView.vue` | AI 面试筹备舱：热门岗位模板、文本 / **URL 解析岗位** / `PDF·DOCX·MD·TXT` 文档三态输入、VIP 题库过滤、`42901` 额度升级引导 |
| `/interviews/:id` | `views/interview/InterviewRoomView.vue` | AI 实时面试舱：一次性 60s 安全票据连接 `/ws/interview`（URL 零 JWT）、8 阶段进度轨、粒子思考球联动、RAG 降级与 `score_failed` 零伪造提示、10 分钟断线重连、语音转文字、`GlassSlideToConfirm` 防误触提前终止、`GlassSheet` 实时评分抽屉 |
| `/interviews` | `views/interview/InterviewHistoryView.vue` | 面试历史档案：今天 / 昨天 / 7 天内 / 更早时间轴归档、`GlassDateReel` 日期滚轮筛选、一键导出 Markdown、彻底删除记录 |
| `/interviews/:id/report` | `views/report/ReportView.vue` | 深度评估报告：`A/B/C/D` 综合定级、`RadarChartSvg` 动态多维能力雷达图、优势与盲区、`GlassAccordion` 逐题快照与追问复盘、靶向复习计划打卡 |
| `/membership` | `views/membership/MembershipView.vue` | 会员权益中心：身份与配额环、免费/VIP 对比、下单 + `GlassSlideToConfirm` 右滑模拟支付 + `sweepPage` 鎏金扫幕解锁、`mockPaymentEnabled` 开关保护、本机订单流水 |
| `/profile` | `views/profile/ProfileView.vue` | 个人成长中心：完整求职画像编辑（`/user/edit`）、安全改密、365 天年度签到热力图、薄弱点分布、光学材质与减弱动效设置 |

### 管理员玻璃驾驶舱（`AdminLayout`，需 `ADMIN` 角色）

| 路由路径 | 视图组件 | 核心能力 |
|---|---|---|
| `/admin/dashboard` | `views/admin/AdminDashboardView.vue` | 六域全局运行态势大屏（用户/内容/面试/会员营收/导入/审计）、面试状态分布条、平台配额参数快照、最近写操作流（含 30s 缓存说明） |
| `/admin/banks`（兼容 `/admin/questions`） | `views/admin/AdminBanksView.vue` | 官方题库与题目双栏运营台：官方题库 CRUD、`GlassSwitch` VIP 专享切换、AI 文档导入、官方题目 CRUD 与批量删除 |
| `/admin/users` | `views/admin/AdminUsersView.vue` | 用户与权限治理：多条件检索、头像展示、`pageSize <= 20` 合规分页、新增/编辑/角色实时授权、防自删保护与滑动危险删除 |
| `/admin/audit-logs` | `views/admin/AdminAuditLogsView.vue` | 不可变操作审计日志：多维检索、`GlassDateReel` 起止日期筛选、`GlassSheet` 单条快照详情抽屉与 `TraceId` 一键复制 |

---

## 4. 前端先行扩展能力说明（E1 – E7）

以下高价值体验已在前端通过本地持久化（`stores/practiceLocal.ts`）或静态模板（`src/mocks/`）先行落地，并在界面显著标注「本地记录 / 本地偏好预览」，不影响任何后端真实数据契约：

- **E1**：刷题掌握度（已掌握 / 模糊 / 待强化）、收藏夹、错题本与单题 Markdown 笔记（按用户 ID 隔离存储于 `localStorage`）。
- **E2**：工作台求职冲刺目标岗位、面试日期与每日刷题目标设定。
- **E3**：沉浸刷题页按题型与标签生成的结构化答题框架与高频追问预演模板（`src/mocks/practiceHints.ts`）。
- **E4**：面试筹备舱 4 套热门岗位 JD/简历模板与面试官风格/题量偏好（`src/mocks/interviewPresets.ts`）。
- **E5**：实时面试舱基于浏览器原生 `SpeechRecognition` 的语音转文字听写（不支持环境自动无感降级）。
- **E6**：沉浸刷题页可调时长番茄专注计时器。
- **E7**：会员中心本机订单流水历史记录与待支付订单续付入口。

---

## 5. 相关设计文档

- [前端 Vue 3 重构方案](../docs/前端设计/前端Vue3重构方案.md)
- [前端 Vue 3 重构跟踪](../docs/前端设计/前端Vue3重构跟踪.md)
- [后端接口文档](../docs/接口文档/后端接口文档.md)
