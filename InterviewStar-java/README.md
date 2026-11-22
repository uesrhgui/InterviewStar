# InterviewStar 后端服务

InterviewStar 后端统一使用 JDK 21。Phase 1 提供应用骨架、统一返回与异常规范、链路追踪、请求与审计 AOP、健康检查和本地基础设施配置；Phase 2 增加 Flyway 与 MyBatis-Plus 持久化能力；Phase 3 增加注册、登录、当前用户查询、BCrypt 密码存储、JWT 认证、账户状态检查和角色授权；Phase 4 增加官方与个人题库、题目、多对多关系、所有权校验、事务内索引 outbox、AI 只读查询门面，以及经用户批准迁移的 Sentinel 与 CounterManager。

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
- Docker Desktop 或兼容的 Docker 运行环境，用于后续启动 Milvus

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

注册请求使用 `userAccount`、`userPassword` 和 `checkPassword`，登录请求只使用 `userAccount` 和 `userPassword`。账号至少包含 4 个字符；密码至少包含 8 个字符，且 UTF-8 编码后不超过 72 字节，避免 BCrypt 输入被截断。`checkPassword` 必填且必须与 `userPassword` 一致，不一致时返回 HTTP 400，不会创建用户。

注册成功只返回新用户 ID，不自动签发令牌。登录返回 `token`、`tokenType`、`expiresIn` 及其他 `LoginUserVO` 字段。后续请求通过 `Authorization: Bearer <token>` 携带令牌。

管理员创建的账号保留旧系统默认密码 `12345678`，数据库只保存 BCrypt 哈希。注销时，系统把令牌 SHA-256 哈希保存到 Redis，直到令牌自然过期；每个新 JWT 都包含唯一 `jti`。经用户确认，旧 `unionId/mpOpenId` 查询条件已删除，因为当前 `users` 表不包含这些字段。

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

## 启动应用

根据 `.env.example` 配置所需环境变量，包括 `JWT_SECRET`，然后执行：

```bash
make run
```

健康检查地址：

```text
GET http://localhost:9090/health
```
