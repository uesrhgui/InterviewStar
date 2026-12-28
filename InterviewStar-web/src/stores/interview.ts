import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { ThinkingOrbState } from '@thegw/liquidglass-vue'
import type {
  InterviewQuestionSnapshot,
  InterviewSession,
  InterviewWsServerMessage,
} from '@/api/types'

export interface InterviewStageDef {
  key: string
  label: string
  shortLabel: string
}

export const INTERVIEW_STAGES: readonly InterviewStageDef[] = [
  { key: 'jd_analysis', label: 'JD 分析', shortLabel: 'JD' },
  { key: 'resume_match', label: '简历匹配', shortLabel: '简历' },
  { key: 'rag_retrieval', label: '题库检索', shortLabel: '检索' },
  { key: 'question_plan', label: '出题规划', shortLabel: '规划' },
  { key: 'question_assemble', label: '题目生成', shortLabel: '组题' },
  { key: 'interview', label: '模拟面试', shortLabel: '问答' },
  { key: 'evaluation', label: '评估报告', shortLabel: '评估' },
  { key: 'review_plan', label: '复习计划', shortLabel: '复盘' },
] as const

export interface ScoreRecord {
  id: string
  questionNum: number
  isFollowUp: boolean
  score: number | null
  scoreStatus: 'SCORED' | 'FAILED'
  feedback: string
  hit: string[]
  missed: string[]
  questionText?: string
}

export interface InterviewTurn {
  id: string
  questionNum: number
  isFollowUp: boolean
  question: string
  answer?: string
  score?: number | null
  scoreStatus?: 'SCORED' | 'FAILED' | 'PENDING'
  feedback?: string
  hit?: string[]
  missed?: string[]
}

const TERMINAL_SESSION_STATUSES = new Set([
  'COMPLETED',
  'TERMINATED',
  'INTERRUPTED',
  'FAILED',
])

export function isTerminalSessionStatus(status?: string | null): boolean {
  return Boolean(status && TERMINAL_SESSION_STATUSES.has(status.toUpperCase()))
}

export const useInterviewStore = defineStore('interview', () => {
  const interviewId = ref<number | null>(null)
  const session = ref<InterviewSession | null>(null)
  const notFound = ref(false)
  const loadingSession = ref(false)

  const connected = ref(false)
  const connecting = ref(false)
  const reconnecting = ref(false)
  const reconnectAttempts = ref(0)
  const disconnectedAt = ref<number | null>(null)

  const stage = ref('')
  const stageMessage = ref('')
  const progressCurrent = ref(0)
  const progressTotal = ref(0)

  const questionNum = ref(0)
  const questionTotal = ref(0)
  const question = ref('')
  const waitingForAnswer = ref(false)
  const answerPending = ref(false)

  const scores = ref<ScoreRecord[]>([])
  const turns = ref<InterviewTurn[]>([])

  const report = ref('')
  const reviewPlan = ref('')
  const reportReady = ref(false)
  const reviewReady = ref(false)

  const degraded = ref(false)
  const scoreFailedCount = ref(0)
  const lastScoreFailedMessage = ref('')
  const terminated = ref(false)
  const interrupted = ref(false)
  const complete = ref(false)
  const error = ref('')

  const isFailed = computed(() => session.value?.status?.toUpperCase() === 'FAILED')

  const isFinished = computed(() => {
    if (complete.value || terminated.value || interrupted.value || isFailed.value) return true
    return isTerminalSessionStatus(session.value?.status)
  })

  const activeStageIndex = computed<number>(() => {
    const s = stage.value
    if (!s) {
      if (session.value?.status?.toUpperCase() === 'COMPLETED') {
        return INTERVIEW_STAGES.length
      }
      return -1
    }
    if (s === 'completed') return INTERVIEW_STAGES.length
    if (s === 'memory_loaded' || s.startsWith('jd_analysis')) return 0
    if (s.startsWith('resume_match')) return 1
    if (s === 'rag_degraded' || s.startsWith('rag_retrieval')) return 2
    if (s === 'question_plan') return 3
    if (s.startsWith('question_assemble') || s === 'question_plan_done') return 4
    if (
      s.startsWith('interview') ||
      s.startsWith('review_weak') ||
      s === 'score_failed' ||
      s === 'terminated' ||
      s === 'interrupted'
    ) {
      return 5
    }
    if (s.startsWith('evaluation')) return 6
    if (s.startsWith('review_plan')) return 7
    return INTERVIEW_STAGES.findIndex((item) => s.startsWith(item.key))
  })

  const averageScore = computed<number | null>(() => {
    const valid = scores.value.filter(
      (item): item is ScoreRecord & { score: number } =>
        item.scoreStatus === 'SCORED' && typeof item.score === 'number' && Number.isFinite(item.score),
    )
    if (!valid.length) return null
    const sum = valid.reduce((acc, item) => acc + item.score, 0)
    return Math.round((sum / valid.length) * 10) / 10
  })

  const latestScore = computed<ScoreRecord | null>(() => {
    return scores.value.length ? (scores.value[scores.value.length - 1] ?? null) : null
  })

  const orbProfile = computed<{
    state: ThinkingOrbState
    stateBadge: string
    color: string
    label: string
  }>(() => {
    if (isFailed.value) {
      return {
        state: 'idle',
        stateBadge: '异常终止',
        color: '#dc2626',
        label: error.value || '面试执行遇到异常并已保护性结束，未扣减有效评估记录',
      }
    }
    if (interrupted.value || session.value?.status === 'INTERRUPTED') {
      return {
        state: 'idle',
        stateBadge: '超时中断',
        color: '#dc2626',
        label: '连接超时或服务重启，本场面试已中断归档',
      }
    }
    if (terminated.value || session.value?.status === 'TERMINATED') {
      return {
        state: 'idle',
        stateBadge: '已提前结束',
        color: '#d97706',
        label: '面试已提前终止，已完成题目与评分已安全保存',
      }
    }
    if (isFinished.value) {
      return {
        state: 'idle',
        stateBadge: '已完成',
        color: '#059669',
        label: '本场模拟面试已完成，评估报告与复习计划已就绪',
      }
    }
    if (!connected.value && (connecting.value || reconnecting.value)) {
      return {
        state: 'connecting',
        stateBadge: reconnecting.value ? '断线重连中' : '安全建连中',
        color: '#0b99b8',
        label: reconnecting.value
          ? '连接暂时断开，正在使用新一次性票据重连（10 分钟保留窗口）…'
          : '正在签发一次性安全票据并接入 AI 面试官…',
      }
    }
    if (answerPending.value) {
      return {
        state: 'solving',
        stateBadge: '要点核验中',
        color: '#d97706',
        label: '面试官正在核验你的回答要点、评估深度并决定是否追问…',
      }
    }
    if (waitingForAnswer.value && question.value) {
      return {
        state: 'listening',
        stateBadge: '倾听作答中',
        color: '#0d9488',
        label: '面试官正在倾听你的回答，可结合架构思路与项目实践作答',
      }
    }

    const s = stage.value
    if (s === 'rag_degraded' || s.startsWith('rag_retrieval')) {
      return {
        state: 'searching',
        stateBadge: '知识库检索',
        color: '#0b99b8',
        label: stageMessage.value || '正在从授权题库双路召回高匹配考题…',
      }
    }
    if (s.startsWith('question_plan') || s.startsWith('question_assemble')) {
      return {
        state: 'planning',
        stateBadge: '出题编排中',
        color: '#0d9488',
        label: stageMessage.value || '正在结合岗位要求与薄弱点动态规划出题链路…',
      }
    }
    if (s.startsWith('review_weak')) {
      return {
        state: 'working',
        stateBadge: '薄弱点追问',
        color: '#d97706',
        label: stageMessage.value || '正在针对低分知识点组织巩固追问…',
      }
    }
    if (s.startsWith('evaluation') || s.startsWith('review_plan')) {
      return {
        state: 'writing',
        stateBadge: '报告生成中',
        color: '#4f46e5',
        label: stageMessage.value || '正在生成结构化评估报告与靶向复习计划…',
      }
    }
    return {
      state: 'thinking',
      stateBadge: '画像解析中',
      color: '#1463df',
      label: stageMessage.value || 'AI 面试官正在深度解析 JD 与简历画像…',
    }
  })

  function reset(nextInterviewId: number | null = null) {
    interviewId.value = nextInterviewId
    session.value = null
    notFound.value = false
    loadingSession.value = false
    connected.value = false
    connecting.value = false
    reconnecting.value = false
    reconnectAttempts.value = 0
    disconnectedAt.value = null
    stage.value = ''
    stageMessage.value = ''
    progressCurrent.value = 0
    progressTotal.value = 0
    questionNum.value = 0
    questionTotal.value = 0
    question.value = ''
    waitingForAnswer.value = false
    answerPending.value = false
    scores.value = []
    turns.value = []
    report.value = ''
    reviewPlan.value = ''
    reportReady.value = false
    reviewReady.value = false
    degraded.value = false
    scoreFailedCount.value = 0
    lastScoreFailedMessage.value = ''
    terminated.value = false
    interrupted.value = false
    complete.value = false
    error.value = ''
  }

  function setConnected(next: boolean) {
    connected.value = next
    if (next) {
      connecting.value = false
      reconnecting.value = false
      reconnectAttempts.value = 0
      disconnectedAt.value = null
    }
  }

  function hydrateFromSnapshots(
    nextSession: InterviewSession | null,
    snapshots: InterviewQuestionSnapshot[] = [],
  ) {
    if (nextSession) {
      session.value = nextSession
      if (nextSession.status === 'COMPLETED') {
        complete.value = true
        stage.value = stage.value || 'completed'
      } else if (nextSession.status === 'TERMINATED') {
        terminated.value = true
        complete.value = true
        stage.value = stage.value || 'terminated'
      } else if (nextSession.status === 'INTERRUPTED') {
        interrupted.value = true
        stage.value = stage.value || 'interrupted'
      } else if (nextSession.status === 'FAILED') {
        complete.value = true
        error.value = error.value || '面试执行异常结束'
      }
    }

    if (snapshots.length && turns.value.length === 0) {
      const rebuiltTurns: InterviewTurn[] = []
      const rebuiltScores: ScoreRecord[] = []

      for (const snap of snapshots) {
        const answerText = snap.userAnswer ?? snap.answer
        const isScored = snap.scoreStatus === 'SCORED' && typeof snap.score === 'number'
        const isFailed = snap.scoreStatus === 'FAILED'

        rebuiltTurns.push({
          id: `snap-${snap.id}`,
          questionNum: snap.questionNo,
          isFollowUp: false,
          question: snap.questionSnapshot,
          answer: answerText,
          score: isScored ? Number(snap.score) : null,
          scoreStatus: isScored ? 'SCORED' : isFailed ? 'FAILED' : 'PENDING',
          feedback: snap.feedback,
          hit: snap.keyPointsHit ?? [],
          missed: snap.keyPointsMissed ?? [],
        })

        if (isScored || isFailed) {
          rebuiltScores.push({
            id: `snap-score-${snap.id}`,
            questionNum: snap.questionNo,
            isFollowUp: false,
            score: isScored ? Number(snap.score) : null,
            scoreStatus: isScored ? 'SCORED' : 'FAILED',
            feedback: snap.feedback || (isFailed ? '评分模型输出异常，未记录虚构默认分' : ''),
            hit: snap.keyPointsHit ?? [],
            missed: snap.keyPointsMissed ?? [],
            questionText: snap.questionSnapshot,
          })
        }

        if (snap.followUpQuestion) {
          const fuScored = typeof snap.followUpScore === 'number'
          rebuiltTurns.push({
            id: `snap-${snap.id}-followup`,
            questionNum: snap.questionNo,
            isFollowUp: true,
            question: snap.followUpQuestion,
            answer: snap.followUpAnswer,
            score: fuScored ? Number(snap.followUpScore) : null,
            scoreStatus: fuScored ? 'SCORED' : 'PENDING',
          })
        }
      }

      turns.value = rebuiltTurns
      scores.value = rebuiltScores

      // 如果最后一道快照尚未作答且会话仍在进行中，预先恢复题目显示
      const lastSnap = snapshots[snapshots.length - 1]
      if (lastSnap && !(lastSnap.userAnswer ?? lastSnap.answer) && !isFinished.value && !question.value) {
        questionNum.value = lastSnap.questionNo
        question.value = lastSnap.questionSnapshot
      }
    }
  }

  function markAnswerSubmitted(answerContent: string) {
    answerPending.value = true
    waitingForAnswer.value = false
    const lastTurn = turns.value[turns.value.length - 1]
    if (lastTurn && !lastTurn.answer) {
      lastTurn.answer = answerContent
    }
  }

  function receive(raw: InterviewWsServerMessage | Record<string, unknown>) {
    const message = raw as InterviewWsServerMessage
    const type = String(message.type || '')

    if (type === 'connected') {
      error.value = ''
      return
    }

    if (type === 'stage_change') {
      const nextStage = String(message.stage || '')
      const nextMsg = String(message.message || '')
      stage.value = nextStage
      if (nextMsg) {
        stageMessage.value = nextMsg
      }
      if (nextStage === 'rag_degraded') {
        degraded.value = true
      }
      if (nextStage === 'interrupted') {
        interrupted.value = true
        waitingForAnswer.value = false
        answerPending.value = false
      }
      if (nextStage === 'terminated') {
        terminated.value = true
        waitingForAnswer.value = false
        answerPending.value = false
      }
      if (nextStage === 'score_failed') {
        scoreFailedCount.value += 1
        lastScoreFailedMessage.value = nextMsg || '本题评分失败，已如实记录且不使用默认 50 分'
        answerPending.value = false
        const lastTurn = turns.value[turns.value.length - 1]
        if (lastTurn && !lastTurn.scoreStatus) {
          lastTurn.scoreStatus = 'FAILED'
          lastTurn.score = null
        }
        scores.value = [
          ...scores.value,
          {
            id: `score-failed-${Date.now()}-${scores.value.length}`,
            questionNum: questionNum.value,
            isFollowUp: Boolean(lastTurn?.isFollowUp),
            score: null,
            scoreStatus: 'FAILED',
            feedback: lastScoreFailedMessage.value,
            hit: [],
            missed: [],
            questionText: lastTurn?.question || question.value,
          },
        ]
      }
      if (typeof message.current === 'number') {
        progressCurrent.value = message.current
      }
      if (typeof message.total === 'number') {
        progressTotal.value = message.total
      }
      return
    }

    if (type === 'question') {
      const nextContent = String(message.content || '')
      const rawNum = typeof message.question_num === 'number' ? message.question_num : Number(message.question_num || 0)
      const isFollowUp =
        rawNum <= 0 ||
        (rawNum === questionNum.value &&
          turns.value.some((t) => t.questionNum === rawNum && Boolean(t.answer)))
      const resolvedNum = rawNum > 0 ? rawNum : Math.max(1, questionNum.value)

      question.value = nextContent
      questionNum.value = resolvedNum
      if (typeof message.total === 'number' && message.total > 0) {
        questionTotal.value = message.total
      }
      if (!stage.value || stage.value.startsWith('question_')) {
        stage.value = 'interview'
      }
      waitingForAnswer.value = true
      answerPending.value = false
      error.value = ''

      // 重连时后端会重推当前未作答的同一道题，避免重复插入空白回合
      const lastTurn = turns.value[turns.value.length - 1]
      if (!lastTurn || lastTurn.question !== nextContent || Boolean(lastTurn.answer)) {
        turns.value = [
          ...turns.value,
          {
            id: `turn-${resolvedNum}-${turns.value.length + 1}`,
            questionNum: resolvedNum,
            isFollowUp,
            question: nextContent,
            scoreStatus: 'PENDING',
          },
        ]
      }
      return
    }

    if (type === 'score') {
      const numericScore =
        typeof message.score === 'number' && Number.isFinite(message.score)
          ? Number(message.score)
          : Number(message.score ?? 0)
      const feedback = String(message.feedback || '')
      const hit = Array.isArray(message.key_points_hit) ? message.key_points_hit.map(String) : []
      const missed = Array.isArray(message.key_points_missed)
        ? message.key_points_missed.map(String)
        : []

      answerPending.value = false
      const lastTurn = turns.value[turns.value.length - 1]
      if (lastTurn) {
        lastTurn.score = numericScore
        lastTurn.scoreStatus = 'SCORED'
        lastTurn.feedback = feedback
        lastTurn.hit = hit
        lastTurn.missed = missed
      }

      scores.value = [
        ...scores.value,
        {
          id: `score-${Date.now()}-${scores.value.length}`,
          questionNum: lastTurn?.questionNum || questionNum.value || scores.value.length + 1,
          isFollowUp: Boolean(lastTurn?.isFollowUp),
          score: numericScore,
          scoreStatus: 'SCORED',
          feedback,
          hit,
          missed,
          questionText: lastTurn?.question || question.value,
        },
      ]
      return
    }

    if (type === 'report') {
      report.value = String(message.content || '')
      reportReady.value = true
      return
    }

    if (type === 'review_plan') {
      reviewPlan.value = String(message.content || '')
      reviewReady.value = true
      return
    }

    if (type === 'error') {
      error.value = String(message.message || message.content || '面试处理失败')
      answerPending.value = false
      return
    }

    if (type === 'interview_complete') {
      complete.value = true
      waitingForAnswer.value = false
      answerPending.value = false
      if (!terminated.value && !interrupted.value && !stage.value.startsWith('terminated')) {
        stage.value = 'completed'
      }
    }
  }

  return {
    interviewId,
    session,
    notFound,
    loadingSession,
    connected,
    connecting,
    reconnecting,
    reconnectAttempts,
    disconnectedAt,
    stage,
    stageMessage,
    progressCurrent,
    progressTotal,
    questionNum,
    questionTotal,
    question,
    waitingForAnswer,
    answerPending,
    scores,
    turns,
    report,
    reviewPlan,
    reportReady,
    reviewReady,
    degraded,
    scoreFailedCount,
    lastScoreFailedMessage,
    terminated,
    interrupted,
    complete,
    error,
    isFailed,
    isFinished,
    activeStageIndex,
    averageScore,
    latestScore,
    orbProfile,
    reset,
    setConnected,
    hydrateFromSnapshots,
    markAnswerSubmitted,
    receive,
  }
})
