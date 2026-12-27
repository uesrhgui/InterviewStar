# InterviewStar Web（Vue 3 + LiquidGlass-Vue）

基于 **Vue 3.5 + TypeScript + Vite + Pinia + Vue Router 4 + `@thegw/liquidglass-vue`** 重构的 InterviewStar 光学交互前端。

## 开发与验证

```bash
# 安装依赖
npm install

# 启动本地开发服务（默认 http://localhost:5173，自动代理 /api 与 /ws 到 http://localhost:9090）
npm run dev

# 类型检查
npm run type-check

# 运行单元测试
npm run test

# 生产构建
npm run build
```

## 设计与阶段文档

- [前端Vue3重构方案](../docs/前端设计/前端Vue3重构方案.md)
- [前端Vue3重构跟踪](../docs/前端设计/前端Vue3重构跟踪.md)
