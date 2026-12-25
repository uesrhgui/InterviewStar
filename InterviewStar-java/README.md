# InterviewStar 后端服务

InterviewStar 后端统一使用 JDK 21。Phase 1 提供应用骨架、统一返回与异常规范、链路追踪、请求与审计 AOP、健康检查和本地基础设施配置；Phase 2 增加 Flyway 与 MyBatis-Plus 持久化能力；Phase 3 增加注册、登录、当前用户查询、BCrypt 密码存储、JWT 认证、账户状态检查和角色授权；Phase 4 增加官方与个人题库、题目、多对多关系、所有权校验、事务内索引 outbox、AI 只读查询门面，以及经用户批准迁移的 Sentinel 与 CounterManager；Phase 5 增加 PDF、DOCX、Markdown、TXT 文件上传，复用 InterviewAgent 的文档加载与 AI 题目解析实现，并增加严格 JSON 校验、MySQL 导入任务、幂等、配额、安全存储和事务内题目与 outbox 落库；Phase 6 增加 Milvus/BM25 索引同步、异步全量重建、RRF 双路融合、Rerank 和 MySQL 权限复核；Phase 7 增加 JD/简历分析、StateGraph 面试编排、MySQL 题目快照、动态难度、真实评分、条件追问、一次性 WebSocket 票据和同进程断线重连；Phase 15 增加会员内容授权、月度面试额度、会员中心与可关闭的模拟支付；Phase 16 增加管理员系统总览与数据库操作日志。M4 将面试、WebSocket、报告与薄弱点链路拆入独立 `interview-service`，并沿用既有 RAG 与面试摘要契约；M5 将会员订单创建与模拟支付拆入独立 `billing-service`，实现既有 `BillingOrderClient` 内部订单查询契约；M6 正在将认证、用户管理与会员状态接口拆入独立 `identity-service`，主模块已落地，额度预占/确认/释放与会员续期内部契约待单独批准。

完整的当前后端接口清单、请求字段、认证方式、错误码和未实现范围见 [InterviewStar 后端接口文档](../docs/接口文档/后端接口文档.md)。

## 微服务迁移阶段

当前已拆出独立网关 `gateway-service/`、管理后台服务 `admin-service/`、检索引擎 `rag-service/`、面试服务 `interview-service/`、会员账务服务 `billing-service/` 与身份服务 `identity-service/`（M6 主模块已拆出，额度/续期契约待批准）：

| 组件 | 端口 | 说明 |
|---|---:|---|
| Gateway | `9090` | 统一 REST、WebSocket、CORS、traceId 和内部接口隔离 |
| Core 过渡服务 | `9100` | 现有单体应用，通过 `make run-core` 启动 |
| Identity Service | `9101` | 注册登录、JWT、用户管理、资料/改密/签到、会员状态与内部访问上下文 |
| Interview Service | `9103` | 面试 REST、WebSocket、报告、历史导出、薄弱点与额度消费 |
| Billing Service | `9105` | 会员订单、模拟支付、幂等续期与内部订单查询；过渡期直写 `users.member_expire_at`，M6 迁移 Identity |
| Admin Service | `9106` | 系统总览聚合、管理员操作日志查询与内部审计事件接入 |
| RAG Service | `9104` | 独立 outbox 消费、Milvus/BM25 索引、重建与内部召回 |

Gateway、core、Admin Service、RAG Service、Interview Service、Billing Service 与 Identity Service 统一使用 Spring Boot `3.5.16`、Spring Cloud `2025.0.3`、Spring Cloud Alibaba `2025.0.0.0` 和 Nacos Client `3.1.1`。core 注册为 `interviewstar-core`，Gateway 通过 `lb://interviewstar-core` 使用 Nacos 和 LoadBalancer 路由；Identity Service 注册为 `interviewstar-identity`，接管 `/api/v1/user/**`、`/api/v1/membership/me` 并实现既有内部访问上下文契约；Interview Service 注册为 `interviewstar-interview`，接管 `/api/v1/interviews/**`、`/api/v1/users/me/weak-points` 与 `/ws/interview`；Billing Service 注册为 `interviewstar-billing`，接管 `/api/v1/membership/orders` 与 `/api/v1/membership/orders/*/mock-pay`，并通过既有 `BillingOrderClient` 提供内部订单查询；Admin Service 注册为 `interviewstar-admin`，接管 `/api/v1/admin/**`；RAG Service 注册为 `interviewstar-rag`，通过 `/internal/v1/rag/retrieval` 提供内部召回。

内部契约模块位于 `contracts/`，包含公共 Feign 配置、traceId 传播、远端错误映射，以及 Identity、Content、Interview、RAG、Billing、Admin 六组 API 契约。

现有业务链路启动顺序：

```bash
make contracts-install
make run-core
make identity-run
make interview-run
make rag-run
make admin-run
make billing-run
make gateway-run
```

Gateway 将面试、薄弱点与 WebSocket 路由到 `lb://interviewstar-interview`，将会员订单和模拟支付路由到 `lb://interviewstar-billing`，将用户认证/管理接口和会员状态路由到 `lb://interviewstar-identity`，将 `/api/v1/admin/**` 路由到 `lb://interviewstar-admin`，其余路径继续到 `lb://interviewstar-core`。Identity Service、Admin Service、Interview Service 与 Billing Service 均与 core 共用 `JWT_SECRET` 和 Redis 注销黑名单；core 中原用户接口、管理接口、面试接口和会员状态/订单接口暂时保留作为回滚路径。

Interview Service 已通过既有 `RagQuestionClient` 调用 `interviewstar-rag`，再只读共享 MySQL 做最终题目权限复核；core 本地 RAG 只保留作回滚。让 `rag-service` 独占 outbox 消费时，core 需通过 `RAG_OUTBOX_CRON=- make run-core` 关闭增量消费；需要同时关闭 core 启动重建时再设置 `RAG_AUTO_REBUILD=false`。两者不能同时作为增量 outbox 消费者，否则各自进程内 BM25 会出现不同步。

core 默认通过 `CORE_INTERVIEW_RECOVERY_ENABLED=false` 和 `CORE_INTERVIEW_RETENTION_ENABLED=false` 关闭面试启动恢复与保留清理，避免与 Interview Service 同时运行时互相中断会话或重复清理。回滚到 core 时，应先停止 Interview Service，再显式开启两个 `CORE_INTERVIEW_*` 开关并把 Gateway Interview 路由改回 `lb://interviewstar-core`。

Billing 回滚时，先停止 Billing Service，再把 Gateway 的两条会员订单/模拟支付路由改回 `lb://interviewstar-core`；不要同时让 Billing 与 core 承接订单写流量。Billing 在 M5 过渡期直写 `users.member_expire_at` 并只读 `users`、`interview_quota_usage`，M6 Identity Service 拆出后应改为支付成功事件或内部契约。

Identity 回滚时，先停止 Identity Service，再把 Gateway 的 `/api/v1/user/**` 与 `/api/v1/membership/me` 路由改回 `lb://interviewstar-core`。M6 当前仍在过渡期：Billing 仍写 `users.member_expire_at`、Interview 仍写 `interview_quota_usage`，待额度预占/确认/释放与会员续期内部契约获批后再切换写权。

验证：

```bash
make contracts-test
make gateway-test
make admin-test
make rag-test
make interview-test
make billing-test
make identity-test
curl http://localhost:9090/api/v1/system/ping
curl http://localhost:9101/health
curl http://localhost:9103/health
curl http://localhost:9105/health
curl http://localhost:9106/health
curl http://localhost:9104/health
```

详细说明见 [Gateway 说明](gateway-service/说明.md)、[Admin Service 说明](admin-service/说明.md)、[RAG Service 说明](rag-service/说明.md)、[Interview Service 说明](interview-service/说明.md)、[Billing Service 说明](billing-service/说明.md) 和 [Identity Service 说明](identity-service/说明.md)。

## 代码与文档规范

- 所有注释、提示信息和文档均以中文为主；既有代码中的英文提示信息不追溯修改。
- 每个 Java 类、接口、枚举、记录和注解都必须编写有意义的中文 Javadoc，并包含 `@author juntroy` 与 `了解我：www.junnote.cn`。
- 每个显式方法、构造器和注解元素都必须说明用途，并根据需要说明参数、返回值与异常。
- 私有方法、覆盖方法和测试方法遵循相同规则，Lombok 生成的方法除外。
- 普通业务优先复制答案宇宙并进行最小必要适配，AI 功能优先复制 InterviewAgent；不得擅自增删功能或改变技术方案。

## 环境要求

- JDK 21
- Maven 3.9+
- 本机运行 MySQL 8
- 本机运行 Redis 7 或更高版本
- Docker Desktop 或兼容的 Docker 运行环境，用于启动 Milvus

启动应用前，先创建本地 MySQL 数据库：

```bash
mysql -u root -p < ../sql/interviewstar_init.sql
```

## 运行测试

```bash
mvn test
```

在当前 macOS 与 Docker Desktop 环境中，如果 Testcontainers 无法自动发现 Docker Socket，使用以下命令：

```bash
DOCKER_HOST=unix://$HOME/.docker/run/docker.sock \
DOCKER_API_VERSION=1.41 \
TESTCONTAINERS_RYUK_DISABLED=true \
mvn test
```

## 启动本地基础设施

先确保本机 MySQL 和 Redis 已启动。Docker Compose 只启动 Milvus、etcd 和 MinIO，不会重复启动 MySQL 或 Redis 容器。

```bash
make infra-up
```

等价命令：

```bash
docker compose up -d
```

## 用户认证接口

所有接口统一使用 `/api/v1` 前缀和标准 `BaseResponse` 返回结构。

| 方法 | 路径 | 认证方式 | 用途 |
|------|------|----------|------|
| POST | `/user/register` | 公开 | 注册 `USER` 账号并返回用户 ID |
| POST | `/user/login` | 公开 | 登录并随 `LoginUserVO` 返回令牌 |
| POST | `/user/logout` | Bearer JWT | 在 Redis 中注销当前令牌 |
| GET | `/user/get/login` | Bearer JWT | 返回当前 `LoginUserVO` |
| POST | `/user/add` | `ADMIN` | 使用旧系统默认密码创建用户 |
| POST | `/user/delete` | `ADMIN` | 逻辑删除用户 |
| POST | `/user/update` | `ADMIN` | 更新用户资料或角色 |
| POST | `/user/edit` | Bearer JWT | 编辑当前用户的详细资料 |
| GET | `/user/get` | `ADMIN` | 获取用户实体信息，不暴露密码哈希 |
| GET | `/user/get/vo` | `ADMIN` | 获取脱敏 `UserVO` |
| POST | `/user/list/page` | `ADMIN` | 按当前数据库字段分页查询用户 |
| POST | `/user/list/page/vo` | `ADMIN` | 分页查询脱敏用户视图 |
| POST | `/user/update/my` | Bearer JWT | 更新当前用户的基础资料 |
| POST | `/user/update/password` | Bearer JWT | 修改当前用户密码 |
| POST | `/user/add/sign_in` | Bearer JWT | 在 Redis Bitmap 中记录当日签到 |
| GET | `/user/get/sign_in` | Bearer JWT | 查询当前用户年度签到日期 |

注册请求使用 `userAccount`、`userPassword` 和 `checkPassword`，登录请求只使用 `userAccount` 和 `userPassword`。账号至少包含 4 个字符；密码至少包含 8 个字符，且 UTF-8 编码后不超过 72 字节，避免 BCrypt 输入被截断。`checkPassword` 必填且必须与 `userPassword` 一致，不一致时返回 HTTP 400，不会创建用户。自助注册成功默认赠送 30 天会员，管理员后台创建用户不自动赠送。

注册成功只返回新用户 ID，不自动签发令牌。登录返回 `token`、`tokenType`、`expiresIn` 及其他 `LoginUserVO` 字段。后续请求通过 `Authorization: Bearer <token>` 携带令牌。

管理员创建的账号保留旧系统默认密码 `12345678`，数据库只保存 BCrypt 哈希。注销时，系统把令牌 SHA-256 哈希保存到 Redis，直到令牌自然过期；每个新 JWT 都包含唯一 `jti`。经用户确认，旧 `unionId/mpOpenId` 查询条件已删除，因为当前 `users` 表不包含这些字段。

M6 起 `/api/v1/user/**` 经 Gateway 路由到独立 `interviewstar-identity`，上述路径、字段和权限规则保持不变；core 中同路径实现保留为回滚。

必须通过 `JWT_SECRET` 配置至少 32 字节的独立密钥，服务端不提供共享开发默认密钥。被封禁、禁用或删除的账号不能继续使用此前签发的令牌。`/api/v1/user/**` 默认要求认证，表中标记的管理员路径要求 `ADMIN`，其他未公开端点默认拒绝。认证与授权失败统一返回包含 `traceId` 的 JSON 401/403 响应。

## 题库与题目接口

Phase 4 保留旧 `/questionBank/**`、`/question/**` 和 `/questionBankQuestion/**` 路由，同时增加以下 REST 接口：

| 方法 | 路径 | 认证方式 | 用途 |
|------|------|----------|------|
| GET | `/question-banks?scope=OFFICIAL\|MINE` | 官方题库可公开读取；`MINE` 需要 JWT | 分页查询可访问题库 |
| POST | `/question-banks` | Bearer JWT | 创建个人题库 |
| POST | `/questionBank/add` | `ADMIN` | 复用旧接口创建官方题库 |
| PATCH/DELETE | `/question-banks/{id}` | 所有者或 `ADMIN`；官方写操作仅允许 `ADMIN` | 更新或删除题库 |
| GET | `/question-banks/{id}/questions` | 可见官方题库可公开读取；私有题库仅所有者可读 | 分页查询题库题目 |
| POST | `/question-banks/{id}/questions` | 个人题库所有者或 `ADMIN` | 创建个人题目并绑定题库 |
| POST | `/admin/question-banks/{id}/questions` | `ADMIN` | 创建官方题目并绑定题库 |
| PATCH/DELETE | `/questions/{id}` | 所有者或 `ADMIN`；官方写操作仅允许 `ADMIN` | 更新或删除题目 |

其他用户的私有资源统一返回 404。官方题已经关联题库时，只有至少属于一个 `PUBLIC/READY` 官方题库才允许公开读取；从未关联题库的旧孤立官方题保留旧直接读取兼容行为。

删除题库时会删除其题目关系，但只级联删除不再被其他题库引用的个人题目，共享题目保留。题目与关系变化在同一事务中写入索引 outbox。关系绑定与删除操作按固定顺序使用 `SELECT ... FOR UPDATE` 行锁，并在锁定后重新检查状态，避免并发产生孤立关系或误删共享题。

`QuestionQueryFacade` 只提供读取方法，查询范围限定为官方公开题库和当前用户个人题库，不能通过传入 `bankIds` 扩大权限。

Spring Data Redis 与迁移后的 Redisson 计数器共用 `spring.data.redis` 配置。Phase 4 只负责事务内生成 outbox 事件，因此本阶段测试不需要启动 Milvus。

## 文件上传与 AI 题目导入

Phase 5 支持 PDF、DOCX、Markdown 和 TXT 文件。文本提取与 AI 解析以 InterviewAgent 旧实现为底座，AI 只负责把原文转换为结构化题目；后端负责严格 JSON 校验、枚举归一化、去重、配额、MySQL 落库和索引事件生成。

| 方法 | 路径 | 认证方式 | 用途 |
|------|------|----------|------|
| POST | `/question-banks/{bankId}/imports` | 题库所有者或 `ADMIN` | 上传文件并创建或复用导入任务 |
| GET | `/imports/{taskId}` | 任务所有者或 `ADMIN` | 查询提取、解析、落库和索引事件状态 |

上传接口使用 `multipart/form-data`，文件字段名为 `file`，请求头必须携带 `Idempotency-Key`：

```bash
curl -X POST 'http://localhost:9090/api/v1/question-banks/题库ID/imports' \
  -H 'Authorization: Bearer 替换为登录token' \
  -H 'Idempotency-Key: 本次请求的唯一键' \
  -F 'file=@./questions.md'
```

幂等与文件去重规则：

- 同一用户、同一幂等键、同一题库和相同文件返回原任务，不重复创建题目。
- 同一幂等键对应不同题库或不同文件时返回 HTTP 409。
- 不同用户可以使用相同幂等键。
- 同一用户向同一题库重复上传相同文件时，即使更换幂等键也返回原任务。
- 文件哈希基于原始字节 SHA-256，不基于 Base64 文本。

默认配额为单文件 32MB、PDF 200 页、50 个解析段、500 道题、60 次模型调用和每用户每日 10 次新建导入。框架上传上限为 40MB，业务层仍严格限制 32MB。原始文件使用用户 ID、UUID 和安全扩展名保存在受控目录，不能通过原始文件名穿越路径。

AI 输出只允许去除完整代码块包裹，不会修复截断 JSON。单段解析失败最多重试一次；失败原因通过任务详情查询。缺答案题目可以导入，但答案保存为 `NULL` 并记录警告，不伪造参考答案。只有成功写入 MySQL 的题目才会产生 UPSERT outbox 事件；Phase 6 的消费者读取这些事件并建立 Milvus/BM25 索引。

相关配置见 `.env.example`，包括存储目录、文件大小、PDF 页数、分段长度、段数、题目数、模型调用次数、每日导入次数、有界执行器和文件保留期限。当前会记录 `retention_expires_at`，实际到期清理与任务明细匿名化留到 Phase 8 数据生命周期阶段，不表示 Phase 5 已实现自动清理。

文件去重与每日配额在单应用进程内按用户串行化复查，并使用数据库题库锁保护最终落库；第一版不宣称支持多实例分布式导入去重。真实 DashScope 的端到端解析需要用户自行配置密钥并联调，测试中的模型响应均为测试替身。

## 索引与混合检索

Phase 6 不新增 HTTP 接口，后端内部检索入口为：

```java
List<RetrievedQuestion> retrieve(Long userId, List<Long> bankIds, String query, int topK)
```

题目与关系事务继续写入 outbox。消费者使用稳定文档 ID `q_{questionId}` 幂等更新或删除 Milvus/BM25，失败采用有限指数退避，超时未完成的 `PROCESSING` 事件可恢复。题库禁用、删除或关系失效后，即使收到的是 UPSERT，也会根据 MySQL 当前事实撤销旧索引。

应用就绪后通过独立有界执行器异步全量重建，不阻塞启动。重建使用既有 Redisson 锁 `question:index:lock`，单进程内与增量 worker 互斥；重建期间及重建失败后检索均返回 `INDEX_REBUILDING`，直到一次成功重建才恢复，避免暴露部分索引。Milvus 故障时可降级使用 BM25，BM25 故障时可降级使用 Milvus，两路同时不可用返回明确错误，不伪造空召回。

检索顺序为 Milvus 与 BM25 双路召回、RRF 按题目 ID 去重、MySQL `QuestionQueryFacade` 权限复核、Rerank、再次权限收窄。官方使用共享 BM25，个人题目按用户隔离；`bankIds` 只能缩小范围。重排不能加入他人私有题或指定题库之外的题目。

相关环境变量见 `.env.example` 的 `RAG_*` 配置，包括自动重建、outbox cron、批次、重试、超时、有界执行器和 Rerank 模型。测试使用真实 Testcontainers MySQL、真实 BM25/RRF 和外部模型/Milvus 替身，不在自动化套件中调用真实 DashScope 或 Milvus；真实服务端到端联调仍需在本地基础设施启动后单独验收。

## AI 面试后端

M4 起面试接口默认由独立 `interviewstar-interview` 提供，端口 `9103`，路径和 WebSocket 协议与 core 保持一致；core 中同路径实现保留为回滚路径，两者不能同时承载面试运行态。

Phase 7 提供四个 REST 入口：创建面试、查询当次会话、查询当次题目快照、签发 WebSocket 票据。创建请求沿用 `jd/resume`，并可指定 `selectedBankIds`；Phase 15 起按自然月限额，普通用户每月 1 场、有效会员每月 3 场，管理员不限。所有会话和题目仅所有者可读，响应不包含原始 JD、简历或作答前的参考答案快照。

面试复用 InterviewAgent 的 JDAnalyzer、ResumeMatcher、QuestionPlanner、Interviewer 和 StateGraph 主体。题目在实际展示前写入 `interview_question`，包含题目、参考答案、来源、题型和难度快照；题库后续编辑不会改变历史快照。动态难度保持 8/5/2 阶段上限、每阶段 medium 重置和连续两题调档。评分失败重试一次后保存 `FAILED` 与空分数，不提供默认 50 分。

WebSocket 地址为 `/ws/interview?ticket=一次性票据`。票据 60 秒有效、只能原子消费一次，并绑定用户和面试；长期 JWT 不放入 URL。客户端使用 `start_interview`、`answer`、`quit_interview`，所有消息携带 `interviewId`。同进程断线后 10 分钟内可用新票据恢复当前问题与回答队列，超时或进程重启将活动面试标记为 `INTERRUPTED`。

JD/简历支持纯文本、既有 `[FILE:]` 格式和 HTTP(S) URL。URL 输入限制非公网地址、DNS 重绑定、3 次跳转、15 秒请求超时和 1MB 响应体。相关 `INTERVIEW_*` 配置见 `.env.example`。

Phase 8 已接入旧 Evaluator/ReviewPlanner：报告与复习计划保存到 `interview_report`，低分主题写入 `user_weak_point`，支持当次报告查询、主动删除、180 天原文清理和 365 天报告/快照清理。未回答或全部评分失败不生成虚构报告。

Phase 9–10 已完成 React SPA：登录注册、官方/个人题库、题目增删改、文件导入进度、刷题、签到、个人中心、面试设置、票据连接、答题、评分、RAG 降级、断线重连和当次报告。前端位于 `InterviewStar-web/`，开发地址为 `http://127.0.0.1:5173`，通过 Vite 代理访问 9090 后端。

Phase 14 增加本人历史记录：`GET /api/v1/interviews` 支持岗位、状态和日期筛选；前端 `/interviews` 按今天、昨天、7 天内、更早分组展示，右侧查看报告和逐题快照，可删除或导出 Markdown。历史只读取已保存的快照，不重新读取当前题库；旧 `interview_records` 迁移按用户要求由用户自行处理。

体验环境当前使用 Docker 容器 `interviewstar-experience-mysql` 的 3307 端口，仅用于本机验收；普通本地运行仍默认使用 `.env` 中的 3306。Milvus 未启动时，混合检索按既有设计降级到 BM25/LLM，不影响题库管理和面试主流程。

## 会员模块

会员接口统一位于 `/api/v1/membership`：

| 方法 | 路径 | 用途 |
|---|---|---|
| GET | `/me` | 查询会员状态、到期时间和本月面试额度 |
| POST | `/orders` | 创建待支付会员订单 |
| POST | `/orders/{orderNo}/mock-pay` | 模拟支付并开通/顺延会员 |

M5 起 `/orders` 与 `/orders/{orderNo}/mock-pay` 默认由独立 `interviewstar-billing` 提供，端口 `9105`；M6 起 `GET /me` 默认由独立 `interviewstar-identity` 提供，端口 `9101`。core 中订单与会员状态接口保留为回滚路径，正常运行时不能与独立服务同时承接对应写流量。

默认套餐为 30 天、19.90 元；自助注册赠送 30 天会员体验，管理员后台创建用户不赠送。普通用户每月 1 次 AI 面试，有效会员每月 3 次，管理员不限。官方题库和官方题目可标记为 `memberOnly`，个人资源不能设为会员专享。非会员访问锁定内容返回 `40301`，面试额度耗尽返回 `42901`。

支付当前只实现模拟回调，不会真实扣款。相关配置见 `.env.example` 的 `MEMBERSHIP_*`；生产环境必须设置 `MEMBERSHIP_MOCK_PAYMENT_ENABLED=false`，待接入微信/支付宝后再开放购买。

Phase 15 数据库结构由 Flyway `V2__membership_and_interview_quota.sql` 管理。升级并重启后端时会自动执行 V2；执行前请备份现有数据库，不要手工修改已冻结的 V1。

## 管理员总览与操作日志

管理员接口位于 `/api/v1/admin`：

| 方法 | 路径 | 用途 |
|---|---|---|
| GET | `/dashboard/overview` | 用户、VIP、题库、题目、面试、收入、导入和审计实时指标 |
| POST | `/operation-logs/list` | 操作管理员、动作、资源、结果和日期范围筛选日志 |

当前审计覆盖管理员用户管理、官方/个人题库和题目增删改、题库题目关系绑定/解绑、文件导入。成功和失败均记录；普通用户操作不写入；不保存原始请求体。日志写入使用独立事务，不会影响原业务。

V3 新增 `admin_operation_log` 表，SQL 位于 `src/main/resources/db/migration/V3__admin_operation_log.sql`。可手工执行，也可在重启后由 Flyway 自动执行；若手工执行，脚本使用 `CREATE TABLE IF NOT EXISTS`，后续 Flyway 不会因表已存在而失败。

## 启动应用

完整微服务迁移链路启动：

```bash
cd InterviewStar-java
make contracts-install
make run-core
make interview-run
make rag-run
make admin-run
make gateway-run
```

各服务通过 `.env` 或 `interview-service/.env.example` 等独立模板配置环境变量；`JWT_SECRET`、MySQL、Redis、DashScope 和 Nacos 地址需保持一致。健康检查地址：

```text
GET http://localhost:9090/health
GET http://localhost:9103/health
GET http://localhost:9104/health
GET http://localhost:9106/health
```
