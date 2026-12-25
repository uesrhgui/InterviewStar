# InterviewStar

InterviewStar 是一个 AI 模拟面试与题库练习平台，后端采用 Spring Boot 微服务架构，前端采用 React + TypeScript。项目覆盖题库管理、文档导入、RAG 检索、AI 面试、报告与薄弱点分析、会员体系和管理后台等完整业务链路。

## 主要功能

- 官方与个人题库、题目管理，以及 PDF、DOCX、Markdown、TXT 批量导入
- 基于 Milvus/BM25 混合召回和 Rerank 的题目检索
- 结合岗位描述与简历的 AI 面试、动态追问、实时评分、报告和薄弱点分析
- 用户认证与权限管理、会员权益、月度面试额度和模拟支付
- 管理员系统总览、操作日志和数据统计
- React SPA 提供用户端与管理端界面

## 技术架构

| 模块 | 技术栈 | 说明 |
|---|---|---|
| [`InterviewStar-java/`](InterviewStar-java/) | JDK 21、Spring Boot 3.5、Spring Cloud、MyBatis-Plus、Flyway | Core、Gateway、Identity、Interview、Billing、Admin、RAG 服务及共享契约 |
| [`InterviewStar-web/`](InterviewStar-web/) | React 19、TypeScript、Vite、Tailwind CSS、Zustand | 用户端与管理端 SPA |
| [`sql/`](sql/) | MySQL 8 | 本地数据库初始化脚本 |

后端服务说明与本地启动方式见 [后端 README](InterviewStar-java/README.md)，前端开发方式见 [前端 README](InterviewStar-web/README.md)。

## 快速开始

环境要求：JDK 21、Maven 3.9+、Node.js 20+、MySQL 8、Redis 7+，以及用于运行 Milvus 的 Docker 环境。

1. 初始化本地数据库：

   ```bash
   mysql -u root -p < sql/interviewstar_init.sql
   ```

2. 配置后端环境变量：

   ```bash
   cd InterviewStar-java
   cp .env.example .env
   ```

   按本地环境填写 `.env`。`JWT_SECRET` 必须使用至少 32 字节的独立随机值；`.env` 已被 `.gitignore` 排除，请勿提交真实凭据。

3. 启动基础设施。前端接入说明和其余服务命令见前后端 README：

   ```bash
   make infra-up
   make contracts-install
   ```

## 安全配置

各模块的 `.env.example` 只包含变量名与本地默认值。MySQL、Redis、Nacos、DashScope API Key 和 JWT 密钥都需要通过环境变量或本地 `.env` 注入。模拟支付只用于本地验收，生产部署前应设置 `MEMBERSHIP_MOCK_PAYMENT_ENABLED=false` 并接入真实支付与回调校验。

## 许可证

本项目采用 [MIT License](LICENSE)。
