import { computed, onUnmounted, ref, watch, type Ref } from 'vue'
import { ApiError } from '@/api/client'
import {
  getInterview,
  getInterviewQuestions,
  issueInterviewTicket,
} from '@/api/interviews'
import type { InterviewWsClientMessage } from '@/api/types'
import { isTerminalSessionStatus, useInterviewStore } from '@/stores/interview'

/** 后端保留同进程面试会话的最大重连窗口：10 分钟 */
export const RECONNECT_WINDOW_MS = 10 * 60 * 1000
const MAX_AUTO_RECONNECT_ATTEMPTS = 4

export function buildInterviewWsUrl(ticket: string): string {
  const protocol =
    typeof window !== 'undefined' && window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  const host = typeof window !== 'undefined' && window.location.host ? window.location.host : 'localhost:5173'
  return `${protocol}//${host}/ws/interview?ticket=${encodeURIComponent(ticket)}`
}

export function useInterviewSocket(interviewIdRef: Ref<number>) {
  const store = useInterviewStore()
  const remainingReconnectSec = ref(600)

  let socket: WebSocket | null = null
  let disposed = false
  let startedSent = false
  let reconnectTimer: number | undefined
  let countdownTimer: number | undefined

  const canReconnect = computed(() => {
    return !store.isFinished && !store.notFound && remainingReconnectSec.value > 0
  })

  function clearTimers() {
    if (reconnectTimer !== undefined) {
      window.clearTimeout(reconnectTimer)
      reconnectTimer = undefined
    }
    if (countdownTimer !== undefined) {
      window.clearInterval(countdownTimer)
      countdownTimer = undefined
    }
  }

  function startReconnectCountdown() {
    if (countdownTimer !== undefined || typeof window === 'undefined') return
    countdownTimer = window.setInterval(() => {
      if (!store.disconnectedAt || store.connected || store.isFinished) {
        if (countdownTimer !== undefined) {
          window.clearInterval(countdownTimer)
          countdownTimer = undefined
        }
        return
      }
      const elapsed = Date.now() - store.disconnectedAt
      const left = Math.max(0, Math.ceil((RECONNECT_WINDOW_MS - elapsed) / 1000))
      remainingReconnectSec.value = left
      if (left <= 0) {
        store.receive({
          type: 'stage_change',
          interviewId: interviewIdRef.value,
          stage: 'interrupted',
          message: '断线超过 10 分钟，面试已中断',
        })
        clearTimers()
      }
    }, 1000)
  }

  function closeSocket() {
    if (socket) {
      const current = socket
      socket = null
      current.onopen = null
      current.onmessage = null
      current.onerror = null
      current.onclose = null
      try {
        current.close()
      } catch {
        // 关闭异常忽略
      }
    }
  }

  async function openSocketWithFreshTicket(id: number, shouldStartInterview: boolean) {
    if (disposed || store.isFinished || store.notFound) return

    closeSocket()
    store.connecting = true

    try {
      const ticket = await issueInterviewTicket(id)
      if (disposed || id !== interviewIdRef.value) return

      const wsUrl = buildInterviewWsUrl(ticket)
      const ws = new WebSocket(wsUrl)
      socket = ws

      ws.onopen = () => {
        if (disposed || id !== interviewIdRef.value) {
          ws.close()
          return
        }
        store.setConnected(true)
        remainingReconnectSec.value = 600
        clearTimers()

        if (shouldStartInterview && !startedSent) {
          startedSent = true
          const startMsg: InterviewWsClientMessage = {
            type: 'start_interview',
            interviewId: id,
          }
          ws.send(JSON.stringify(startMsg))
        }
      }

      ws.onmessage = (event) => {
        if (disposed) return
        try {
          const payload = JSON.parse(String(event.data)) as Record<string, unknown>
          if (
            payload.interviewId === undefined ||
            Number(payload.interviewId) === id
          ) {
            store.receive(payload)
          }
        } catch {
          store.error = '收到无法解析的实时消息'
        }
      }

      ws.onclose = () => {
        if (disposed || socket !== ws) return
        socket = null
        store.setConnected(false)
        store.connecting = false

        if (store.isFinished || store.notFound) {
          clearTimers()
          return
        }

        if (!store.disconnectedAt) {
          store.disconnectedAt = Date.now()
          remainingReconnectSec.value = 600
        }
        startReconnectCountdown()

        const elapsed = Date.now() - store.disconnectedAt
        if (
          elapsed < RECONNECT_WINDOW_MS &&
          store.reconnectAttempts < MAX_AUTO_RECONNECT_ATTEMPTS
        ) {
          store.reconnecting = true
          store.reconnectAttempts += 1
          const backoffMs = Math.min(8000, 1500 * Math.pow(2, store.reconnectAttempts - 1))
          reconnectTimer = window.setTimeout(() => {
            void openSocketWithFreshTicket(id, !startedSent)
          }, backoffMs)
        } else {
          store.reconnecting = false
        }
      }
    } catch (reason) {
      store.connecting = false
      store.reconnecting = false
      if (reason instanceof ApiError && (reason.status === 404 || reason.code === 40400)) {
        store.notFound = true
        return
      }
      store.error = reason instanceof Error ? reason.message : '一次性安全票据签发失败'
    }
  }

  async function bootstrapAndConnect(id: number) {
    if (!Number.isFinite(id) || id <= 0) {
      store.notFound = true
      return
    }

    clearTimers()
    closeSocket()
    startedSent = false
    store.reset(id)
    store.loadingSession = true

    try {
      const [sessionRes, questionsRes] = await Promise.allSettled([
        getInterview(id),
        getInterviewQuestions(id),
      ])

      if (disposed || id !== interviewIdRef.value) return

      if (sessionRes.status === 'rejected') {
        const err = sessionRes.reason
        if (err instanceof ApiError && (err.status === 404 || err.code === 40400)) {
          store.notFound = true
          return
        }
        // 若元数据查询非 404 失败，仍尝试直接走票据建连
      }

      const sessionData = sessionRes.status === 'fulfilled' ? sessionRes.value : null
      const snapshots = questionsRes.status === 'fulfilled' ? questionsRes.value : []

      store.hydrateFromSnapshots(sessionData, snapshots)

      if (sessionData && isTerminalSessionStatus(sessionData.status)) {
        return
      }

      // 仅当会话尚未启动（INIT / CREATED 或未获取到状态）时发送 start_interview；
      // 若后端已在 PLANNING / INTERVIEWING / EVALUATING 运行中，直接用新票据重连恢复状态，避免重复启动报错。
      const alreadyRunningOnServer = Boolean(
        sessionData?.status &&
          !['INIT', 'CREATED'].includes(sessionData.status.toUpperCase()),
      )
      if (alreadyRunningOnServer) {
        startedSent = true
      }

      await openSocketWithFreshTicket(id, !alreadyRunningOnServer)
    } finally {
      store.loadingSession = false
    }
  }

  async function reconnectManual() {
    const id = interviewIdRef.value
    if (!canReconnect.value || !Number.isFinite(id) || id <= 0) return
    clearTimers()
    store.error = ''
    store.reconnecting = true
    store.reconnectAttempts = 0
    await openSocketWithFreshTicket(id, !startedSent)
  }

  function sendAnswer(content: string): boolean {
    const trimmed = content.trim()
    if (!trimmed) return false
    if (!socket || socket.readyState !== 1) {
      store.error = '当前连接已断开，请重连后再提交回答'
      return false
    }
    const id = interviewIdRef.value
    const payload: InterviewWsClientMessage = {
      type: 'answer',
      interviewId: id,
      content: trimmed,
    }
    store.markAnswerSubmitted(trimmed)
    socket.send(JSON.stringify(payload))
    return true
  }

  function quitInterview(): Promise<void> {
    return new Promise((resolve, reject) => {
      if (!socket || socket.readyState !== 1) {
        reject(new Error('当前未建立实时连接，无法发送终止指令'))
        return
      }
      const payload: InterviewWsClientMessage = {
        type: 'quit_interview',
        interviewId: interviewIdRef.value,
      }
      socket.send(JSON.stringify(payload))
      resolve()
    })
  }

  watch(
    interviewIdRef,
    (nextId) => {
      disposed = false
      void bootstrapAndConnect(nextId)
    },
    { immediate: true },
  )

  onUnmounted(() => {
    disposed = true
    clearTimers()
    closeSocket()
  })

  return {
    canReconnect,
    remainingReconnectSec,
    reconnectManual,
    sendAnswer,
    quitInterview,
  }
}
