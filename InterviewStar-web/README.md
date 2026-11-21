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

当前前端先复用旧 AI 面试的 WebSocket、消息、评分和报告组件。统一题库、
个人题库管理、历史记录和最终视觉将在 Phase 9、10、13、14 重构。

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

Phase 1 正在搭建 Java 后端基础设施；前端完整重构从 Phase 9 开始。
