import { useCallback, useEffect, useRef } from 'react'
import { issueInterviewTicket } from '../../api/interviews'
import { useInterviewStore } from './interviewStore'

export function useInterviewSocket(interviewId: number) {
  const socketRef = useRef<WebSocket | null>(null)
  const startedRef = useRef(false)
  const disposedRef = useRef(false)
  const reset = useInterviewStore((state) => state.reset)
  const setConnected = useInterviewStore((state) => state.setConnected)
  const receive = useInterviewStore((state) => state.receive)

  const connect = useCallback(async () => {
    try {
      const ticket = await issueInterviewTicket(interviewId)
      if (disposedRef.current) return
      const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
      const socket = new WebSocket(`${protocol}//${window.location.host}/ws/interview?ticket=${encodeURIComponent(ticket)}`)
      socketRef.current = socket
      socket.onopen = () => {
        if (disposedRef.current) return
        setConnected(true)
        if (!startedRef.current) {
          startedRef.current = true
          socket.send(JSON.stringify({ type: 'start_interview', interviewId }))
        }
      }
      socket.onmessage = (event) => {
        const message = JSON.parse(event.data) as Record<string, unknown>
        if (Number(message.interviewId) === interviewId) receive(message)
      }
      socket.onclose = () => {
        if (!disposedRef.current) setConnected(false)
      }
    } catch (reason) {
      useInterviewStore.setState({ error: reason instanceof Error ? reason.message : '票据签发失败' })
    }
  }, [interviewId, receive, setConnected])

  useEffect(() => {
    disposedRef.current = false
    reset()
    void connect()
    return () => {
      disposedRef.current = true
      socketRef.current?.close()
    }
  }, [connect, reset])

  const send = useCallback((message: Record<string, unknown>) => {
    const socket = socketRef.current
    if (socket?.readyState === 1) {
      socket.send(JSON.stringify({ ...message, interviewId }))
    }
  }, [interviewId])

  return { connect, send }
}
