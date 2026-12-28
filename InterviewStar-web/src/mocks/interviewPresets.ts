/**
 * E4 前端先行扩展：面试筹备岗位模板与面试官风格偏好。
 *
 * - 岗位模板只用于一键填入 JD / 简历示例文本，提交时仍走真实 `POST /api/v1/interviews`（jd / resume / selectedBankIds）。
 * - 面试官风格与目标题量当前后端尚未支持，仅保存在本地 sessionStorage 并在面试舱展示为「本地偏好」，
 *   等待 interview-service 扩展 `style` / `targetQuestionCount` 字段后再接入请求体。
 */

export interface InterviewPreset {
  id: string
  role: string
  tag: string
  summary: string
  jd: string
  resume: string
}

export type InterviewerStyle = 'gentle' | 'strict' | 'architect'

export interface InterviewerStyleOption {
  value: InterviewerStyle
  label: string
  description: string
}

export interface LocalInterviewPreference {
  style: InterviewerStyle
  targetQuestions: number
  presetId?: string
  role?: string
  savedAt: string
}

export const INTERVIEW_PRESETS: readonly InterviewPreset[] = [
  {
    id: 'java-backend',
    role: 'Java 后端开发工程师',
    tag: '后端',
    summary: 'Spring Cloud 微服务、MySQL 调优、Redis 缓存与高并发',
    jd: [
      '岗位：Java 后端开发工程师（校招 / 1-3 年）',
      '职责：',
      '1. 负责交易与会员核心系统的微服务设计与开发，保障高并发场景下的稳定性；',
      '2. 参与 MySQL 表结构设计、索引与慢 SQL 优化，设计合理的缓存与一致性方案；',
      '3. 基于 Spring Cloud Alibaba（Nacos、Sentinel、Gateway）完成服务治理与限流降级；',
      '4. 编写单元测试与集成测试，参与 Code Review 与线上问题排查。',
      '要求：',
      '- 扎实的 Java 基础，熟悉集合、并发（JUC、线程池、锁）与 JVM 内存模型、GC 调优；',
      '- 熟悉 Spring Boot / Spring Cloud、MyBatis，理解事务传播与分布式事务方案；',
      '- 熟悉 Redis 数据结构、持久化、缓存穿透 / 击穿 / 雪崩应对；',
      '- 有消息队列（RocketMQ / Kafka）使用经验者优先。',
    ].join('\n'),
    resume: [
      '教育背景：某某大学 软件工程 本科（2023-2027）',
      '技能：Java、Spring Boot、Spring Cloud Alibaba、MyBatis-Plus、MySQL、Redis、RocketMQ、Docker',
      '项目一：InterviewStar 面试星（毕业设计）',
      '- 基于 Spring Cloud Alibaba 将单体拆分为 Gateway + 6 个业务微服务，使用 Nacos 注册发现与 OpenFeign 内部调用；',
      '- 设计面试额度预占（reserve / confirm / release）幂等契约，解决并发创建面试时的超额问题；',
      '- 使用 Redis 实现 JWT 注销黑名单、签到 Bitmap 与一次性 WebSocket 票据。',
      '项目二：校园二手交易平台',
      '- 负责订单模块，基于 Redisson 分布式锁防止超卖，接口 P95 从 420ms 优化至 120ms。',
    ].join('\n'),
  },
  {
    id: 'ai-application',
    role: 'AI 应用开发工程师（RAG / Agent）',
    tag: 'AI',
    summary: 'RAG 检索增强、Agent 编排、向量数据库与大模型工程化',
    jd: [
      '岗位：AI 应用开发工程师（大模型方向）',
      '职责：',
      '1. 负责企业知识库问答、智能面试等大模型应用的设计与落地；',
      '2. 设计 RAG 检索链路（文档切分、Embedding、向量召回、BM25 混合检索、Rerank）；',
      '3. 基于 Spring AI / LangChain 构建多步骤 Agent 工作流，处理工具调用与结构化输出；',
      '4. 建立评测体系，持续优化回答准确率、幻觉率与响应延迟。',
      '要求：',
      '- 熟悉 Java 或 Python，理解 Transformer 基本原理与 Prompt Engineering；',
      '- 有 Milvus / Elasticsearch / pgvector 等向量检索实践经验；',
      '- 了解模型输出 JSON 约束、重试降级与成本控制策略。',
    ].join('\n'),
    resume: [
      '技能：Java、Spring AI Alibaba、Python、Milvus、Elasticsearch、Redis、Prompt Engineering',
      '项目：InterviewStar 智能面试系统',
      '- 实现 Milvus 向量 + BM25 词法双路召回并使用 RRF 融合与 Rerank，召回命中率提升约 18%；',
      '- 基于状态图编排 JD 分析 → 简历匹配 → 出题规划 → 模拟面试 → 评估报告 → 复习计划 8 阶段流程；',
      '- 评分模型输出非法时重试一次并记录失败状态，坚持不使用默认分数伪造结果。',
    ].join('\n'),
  },
  {
    id: 'frontend-vue',
    role: '前端开发工程师（Vue 3）',
    tag: '前端',
    summary: 'Vue 3 组合式 API、TypeScript、性能优化与工程化',
    jd: [
      '岗位：前端开发工程师（Vue 方向）',
      '职责：',
      '1. 负责中后台与 C 端产品的前端架构与核心页面开发；',
      '2. 推进组件库建设、性能优化（首屏、长列表、动画）与可访问性改进；',
      '3. 与后端协作完成实时通信（WebSocket）与复杂交互场景。',
      '要求：',
      '- 熟悉 Vue 3 响应式原理、组合式 API、Pinia、Vue Router；',
      '- 熟练使用 TypeScript，了解 Vite 构建原理与模块分包；',
      '- 理解浏览器渲染流程、事件循环与常见安全问题（XSS / CSRF）。',
    ].join('\n'),
    resume: [
      '技能：Vue 3、TypeScript、Pinia、Vite、Tailwind CSS、Vitest、WebGL 基础',
      '项目：InterviewStar 液态玻璃前端重构',
      '- 使用 Vue 3.5 + LiquidGlass 组件库重写全站，封装 sweepPage 路由扫幕过渡与明暗主题同步刷新；',
      '- 实现一次性票据 WebSocket 面试舱，支持 10 分钟断线自动重连与阶段状态机；',
      '- Markdown 渲染统一经 DOMPurify 清洗，杜绝 XSS。',
    ].join('\n'),
  },
  {
    id: 'go-cloud',
    role: 'Go 云原生开发工程师',
    tag: '云原生',
    summary: 'Go 并发模型、gRPC、Kubernetes 与可观测性',
    jd: [
      '岗位：Go 后端 / 云原生开发工程师',
      '职责：',
      '1. 负责容器平台与网关组件的研发，保障大规模服务的高可用；',
      '2. 设计 gRPC 服务接口与服务网格治理策略；',
      '3. 建设指标、日志、链路追踪一体化可观测体系。',
      '要求：',
      '- 熟悉 Go 语言 goroutine 调度、channel、context 与内存模型；',
      '- 熟悉 Kubernetes 核心对象、Operator 开发与 Helm 部署；',
      '- 了解 Prometheus、OpenTelemetry 等可观测性组件。',
    ].join('\n'),
    resume: [
      '技能：Go、gRPC、Gin、Kubernetes、Docker、Prometheus、MySQL、Redis',
      '项目：轻量级 API 网关',
      '- 基于 Go 实现令牌桶限流与熔断，单机压测 QPS 3.2 万；',
      '- 编写 Kubernetes Operator 实现网关配置热更新，接入 Prometheus 指标与 Grafana 看板。',
    ].join('\n'),
  },
]

export const INTERVIEWER_STYLES: readonly InterviewerStyleOption[] = [
  { value: 'gentle', label: '温和引导', description: '循序渐进，适合首次模拟热身' },
  { value: 'strict', label: '严苛追问', description: '追问细节与边界，贴近大厂技术面' },
  { value: 'architect', label: '架构深挖', description: '侧重系统设计、权衡与项目深度' },
]

const PREFERENCE_KEY_PREFIX = 'is_interview_pref_'

export function saveInterviewPreference(interviewId: number, preference: LocalInterviewPreference) {
  try {
    sessionStorage.setItem(`${PREFERENCE_KEY_PREFIX}${interviewId}`, JSON.stringify(preference))
  } catch {
    // 存储受限时忽略本地偏好
  }
}

export function loadInterviewPreference(interviewId: number): LocalInterviewPreference | null {
  try {
    const raw = sessionStorage.getItem(`${PREFERENCE_KEY_PREFIX}${interviewId}`)
    return raw ? (JSON.parse(raw) as LocalInterviewPreference) : null
  } catch {
    return null
  }
}

export function styleLabelOf(style?: InterviewerStyle): string {
  return INTERVIEWER_STYLES.find((item) => item.value === style)?.label ?? '温和引导'
}
