import type { Question } from '@/api/types'

export interface PracticeHintGuide {
  frameworkTitle: string
  steps: string[]
  followUps: string[]
  pitfalls: string[]
}

const BY_TYPE: Record<string, PracticeHintGuide> = {
  BASIC: {
    frameworkTitle: '原理剖析四步答法（定义 → 底层机制 → 权衡对比 → 生产实践）',
    steps: [
      '先用 1–2 句话精准给出核心定义与解决的痛点问题。',
      '拆解底层数据结构、核心流程或状态机流转细节。',
      '对比同类方案的优缺点与适用边界，避免绝对化结论。',
      '结合真实项目或线上排障经验，说明参数调优与监控关注点。',
    ],
    followUps: [
      '在高并发或极端大数据量下，这个机制会出现什么性能瓶颈？',
      '如果让你从零排查线上相关抖动或故障，第一步会看哪些指标？',
    ],
    pitfalls: [
      '只背概念名词，讲不清触发条件和底层实现代价。',
      '忽略版本差异或默认配置边界条件。',
    ],
  },
  DESIGN: {
    frameworkTitle: '系统设计五维框架（需求量化 → 架构分层 → 数据模型 → 高可用 → 演进）',
    steps: [
      '先澄清核心业务场景、读写比、QPS 与一致性要求（CAP 取舍）。',
      '画出核心链路与存储选型（缓存、消息队列、分库分表或索引）。',
      '重点展开幂等、并发控制、热点打散与降级熔断策略。',
      '给出容量估算、监控告警以及从单体到分布式的平滑演进路径。',
    ],
    followUps: [
      '如果核心下游依赖突然超时 5 秒，如何防止雪崩并保障核心链路？',
      '如何做幂等与对账补偿，避免重复扣减或脏数据？',
    ],
    pitfalls: [
      '一上来堆砌中间件组件，没有结合实际吞吐与成本做取舍。',
      '缺少异常路径（超时、重试、部分失败）的兜底设计。',
    ],
  },
  ALGORITHM: {
    frameworkTitle: '算法题拆解模板（暴力基线 → 性质挖掘 → 复杂度优化 → 边界验证）',
    steps: [
      '先明确输入规模、数据范围与特殊边界（空集、负数、重复值、溢出）。',
      '口述直观暴力解法及复杂度，再指出重复计算或冗余枚举位置。',
      '选择合适的算法范式（双指针、滑动窗口、单调栈、DP、图论/堆）并推导状态转移。',
      '写完核心代码后手工代入极小/极端用例走查一遍。',
    ],
    followUps: [
      '能否在不增加时间复杂度的前提下，把空间复杂度优化到 O(1)？',
      '如果输入改为流式数据或超内存规模，思路需要如何调整？',
    ],
    pitfalls: [
      '边界下标 off-by-one 或未处理空输入 / 单元素场景。',
      '只讲代码细节，没有先说清核心不变量与复杂度证明。',
    ],
  },
  EXPERIENCE: {
    frameworkTitle: '项目经历 STAR-L 复盘法（背景 → 冲突 → 行动 → 量化结果 → 复盘）',
    steps: [
      '简洁交代业务背景、团队规模与你个人独立负责的模块边界。',
      '突出真正的技术难点与备选方案对比（为什么选 A 不选 B）。',
      '用可验证的数据呈现上线收益（P95 延迟、吞吐、故障率、成本）。',
      '主动提炼一条“如果重做一次会如何改进”的深度复盘。',
    ],
    followUps: [
      '在这个方案落地过程中，遇到最棘手的线上问题是什么？怎么定位的？',
      '如果业务量再增长 10 倍，你现在的设计哪一环会最先撑不住？',
    ],
    pitfalls: [
      '只描述“做了什么功能”，没有体现个人技术判断与权衡。',
      '数据指标含糊其辞，无法解释压测或观测口径。',
    ],
  },
}

/**
 * E3 前端先行扩展：根据题型与标签生成结构化答题思路模板（静态写死，待后续接入后端 AI 提示接口）。
 */
export function buildPracticeHint(question: Question | null): PracticeHintGuide {
  const base = BY_TYPE[question?.questionType ?? 'BASIC'] ?? BY_TYPE.BASIC!
  const tags = question?.tagList?.length ? question.tagList : question?.tags ?? []
  const extraFollowUp = tags.length
    ? `结合标签「${tags.slice(0, 3).join(' / ')}」，举一个你在项目中实际权衡取舍的具体案例。`
    : '请用 30 秒总结本题最核心的 3 个得分关键词。'

  return {
    frameworkTitle: base.frameworkTitle,
    steps: [...base.steps],
    followUps: [...base.followUps, extraFollowUp],
    pitfalls: [...base.pitfalls],
  }
}
