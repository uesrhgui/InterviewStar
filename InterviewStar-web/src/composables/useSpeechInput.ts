import { getCurrentInstance, onUnmounted, ref } from 'vue'

/**
 * E5 前端先行扩展：浏览器原生 Web Speech API 语音转文字输入（带优雅降级）。
 * 在不支持 SpeechRecognition / webkitSpeechRecognition 的浏览器或测试环境中自动标记 isSupported = false。
 */

interface SpeechRecognitionAlternativeLike {
  transcript: string
}

interface SpeechRecognitionResultLike {
  readonly isFinal: boolean
  readonly length: number
  [index: number]: SpeechRecognitionAlternativeLike
}

interface SpeechRecognitionEventLike {
  readonly resultIndex: number
  readonly results: {
    readonly length: number
    [index: number]: SpeechRecognitionResultLike
  }
}

interface SpeechRecognitionInstanceLike {
  lang: string
  continuous: boolean
  interimResults: boolean
  onresult: ((event: SpeechRecognitionEventLike) => void) | null
  onerror: ((event: { error?: string }) => void) | null
  onend: (() => void) | null
  start: () => void
  stop: () => void
}

type SpeechRecognitionCtor = new () => SpeechRecognitionInstanceLike

function resolveSpeechCtor(): SpeechRecognitionCtor | null {
  if (typeof window === 'undefined') return null
  const win = window as unknown as {
    SpeechRecognition?: SpeechRecognitionCtor
    webkitSpeechRecognition?: SpeechRecognitionCtor
  }
  return win.SpeechRecognition ?? win.webkitSpeechRecognition ?? null
}

export function useSpeechInput(onFinalText: (text: string) => void) {
  const ctor = resolveSpeechCtor()
  const isSupported = ref(Boolean(ctor))
  const isListening = ref(false)
  const interimText = ref('')
  const speechError = ref('')

  let recognition: SpeechRecognitionInstanceLike | null = null

  function stop() {
    if (recognition && isListening.value) {
      try {
        recognition.stop()
      } catch {
        // 停止异常忽略
      }
    }
    isListening.value = false
    interimText.value = ''
  }

  function start() {
    const SpeechCtor = resolveSpeechCtor()
    if (!SpeechCtor) {
      isSupported.value = false
      return
    }
    speechError.value = ''
    interimText.value = ''

    try {
      const instance = new SpeechCtor()
      instance.lang = 'zh-CN'
      instance.continuous = true
      instance.interimResults = true

      instance.onresult = (event) => {
        let finalChunk = ''
        let interimChunk = ''
        for (let i = event.resultIndex; i < event.results.length; i++) {
          const res = event.results[i]
          if (!res || !res[0]) continue
          if (res.isFinal) {
            finalChunk += res[0].transcript
          } else {
            interimChunk += res[0].transcript
          }
        }
        interimText.value = interimChunk
        if (finalChunk.trim()) {
          onFinalText(finalChunk.trim())
        }
      }

      instance.onerror = (event) => {
        const code = event.error || 'unknown'
        speechError.value =
          code === 'not-allowed'
            ? '麦克风权限被拒绝，请在浏览器地址栏开启麦克风访问权限'
            : `语音识别中断（${code}）`
        isListening.value = false
        interimText.value = ''
      }

      instance.onend = () => {
        isListening.value = false
        interimText.value = ''
      }

      recognition = instance
      instance.start()
      isListening.value = true
    } catch {
      speechError.value = '无法启动浏览器语音识别，请直接使用键盘输入'
      isListening.value = false
    }
  }

  function toggle() {
    if (isListening.value) {
      stop()
    } else {
      start()
    }
  }

  if (getCurrentInstance()) {
    onUnmounted(() => {
      stop()
    })
  }

  return {
    isSupported,
    isListening,
    interimText,
    speechError,
    start,
    stop,
    toggle,
  }
}
