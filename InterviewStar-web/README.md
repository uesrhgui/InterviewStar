# InterviewStar Web

InterviewStar 的统一 React SPA。当前工程由旧 InterviewAgent 前端迁移而来，
保留 WebSocket、面试状态和报告组件作为 Phase 9/10 的实现基础。

## 技术栈

| 类别 | 选型 |
|------|------|
| 框架 | React 19 + TypeScript |
| 构建 | Vite 8 |
| 样式 | Tailwind CSS 4 |
| 状态管理 | Zustand |
| 通信 | WebSocket（面试实时交互）+ REST API（登录注册） |

## 前置条件

1. **Node.js 20+**

```bash
node --version   # 确认已安装
```

2. **后端服务已启动**

前端依赖同级目录的 Java 后端提供 API 和 WebSocket 服务（默认 `localhost:9090`）：

```bash
cd ../InterviewStar-java
docker compose up -d
mvn spring-boot:run
```

## 快速启动

```bash
# 1. 安装依赖
npm install

# 2. 启动开发服务器
npm run dev
```

启动后访问 http://localhost:5173

## 使用流程

当前前端已包含统一登录注册、官方/个人题库、题目管理、AI 面试、历史记录、
会员中心、个人中心，以及管理员系统总览和操作日志。Phase 15 增加会员锁定态、
面试月度额度提示和模拟支付入口。

## 项目结构

```
src/
├── components/               # 现有面试交互组件迁移素材
├── hooks/                    # WebSocket 与状态 hooks
├── api/                      # REST / WebSocket 客户端
├── store/                    # Zustand 状态
├── types/                    # 共享类型
├── App.tsx
└── main.tsx
```

## 常用命令

```bash
npm run dev       # 启动开发服务器（默认 :5173）
npm run build     # 生产构建（输出到 dist/）
npm run preview   # 预览生产构建
npm run lint      # ESLint 检查
```

## 后端连接配置

开发模式下，Vite 代理将请求转发到后端：

- `/api/*` → `http://localhost:9090`（REST API）
- `/ws` → `ws://localhost:9090`（WebSocket）

如果后端端口不是 9090，修改 `vite.config.ts` 中的 proxy 配置。

## 当前状态

Phase 0–14 已完成并通过审查；Phase 15 会员模块和 Phase 16 管理员总览/操作日志
已完成开发并等待审查。

会员中心位于 `/membership`。普通用户每月可创建 1 次 AI 面试，有效会员每月
3 次，管理员不限；会员专享题库和题目会显示锁定态。页面上的“模拟支付并开通”
只用于验收交互，不会产生真实扣款。自助注册的新用户默认赠送 30 天会员体验。

后端首次启动新版时会自动执行 Flyway V2，新增 `member_expire_at`、会员订单、
面试额度记录及题库/题目会员标记。请先备份数据库再启动；生产环境应配置
`MEMBERSHIP_MOCK_PAYMENT_ENABLED=false`。

管理员可通过 `/admin/dashboard` 查看系统核心数据，通过 `/admin/audit-logs`
筛选管理员操作日志。Phase 16 新增 Flyway V3 `admin_operation_log`；可手工执行
对应 SQL，或重启后端由 Flyway 自动创建。
