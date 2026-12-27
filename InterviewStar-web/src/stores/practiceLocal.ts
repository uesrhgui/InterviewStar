import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { useAuthStore } from './auth'

export type MasteryLevel = 'unseen' | 'mastered' | 'fuzzy' | 'review'

export interface LocalOrderRecord {
  orderNo: string
  planName: string
  amountFen: number
  status: 'PENDING' | 'PAID'
  createdAt: string
}

export interface StudyTarget {
  targetRole: string
  targetDate: string
  dailyGoal: number
}

interface UserLocalBucket {
  favorites: number[]
  mistakes: number[]
  mastery: Record<number, MasteryLevel>
  notes: Record<number, string>
  orders: LocalOrderRecord[]
  target: StudyTarget
}

const DEFAULT_BUCKET: UserLocalBucket = {
  favorites: [],
  mistakes: [],
  mastery: {},
  notes: {},
  orders: [],
  target: {
    targetRole: 'Java / AI 后端工程师',
    targetDate: '2027-03-15',
    dailyGoal: 5,
  },
}

function storageKeyFor(userId?: number): string {
  return `is_practice_local_v1_${userId ?? 'guest'}`
}

function loadBucket(userId?: number): UserLocalBucket {
  try {
    const raw = localStorage.getItem(storageKeyFor(userId))
    if (!raw) return structuredClone(DEFAULT_BUCKET)
    const parsed = JSON.parse(raw) as Partial<UserLocalBucket>
    return {
      favorites: Array.isArray(parsed.favorites) ? parsed.favorites : [],
      mistakes: Array.isArray(parsed.mistakes) ? parsed.mistakes : [],
      mastery: parsed.mastery && typeof parsed.mastery === 'object' ? parsed.mastery : {},
      notes: parsed.notes && typeof parsed.notes === 'object' ? parsed.notes : {},
      orders: Array.isArray(parsed.orders) ? parsed.orders : [],
      target: {
        ...DEFAULT_BUCKET.target,
        ...(parsed.target ?? {}),
      },
    }
  } catch {
    return structuredClone(DEFAULT_BUCKET)
  }
}

export const usePracticeLocalStore = defineStore('practiceLocal', () => {
  const auth = useAuthStore()
  const bucket = ref<UserLocalBucket>(loadBucket(auth.user?.id))

  watch(
    () => auth.user?.id,
    (userId) => {
      bucket.value = loadBucket(userId)
    },
  )

  watch(
    bucket,
    (next) => {
      try {
        localStorage.setItem(storageKeyFor(auth.user?.id), JSON.stringify(next))
      } catch {
        // 存储配额受限时静默降级
      }
    },
    { deep: true },
  )

  const favoriteSet = computed(() => new Set(bucket.value.favorites))
  const mistakeSet = computed(() => new Set(bucket.value.mistakes))

  function toggleFavorite(questionId: number) {
    if (favoriteSet.value.has(questionId)) {
      bucket.value.favorites = bucket.value.favorites.filter((id) => id !== questionId)
    } else {
      bucket.value.favorites = [questionId, ...bucket.value.favorites]
    }
  }

  function toggleMistake(questionId: number) {
    if (mistakeSet.value.has(questionId)) {
      bucket.value.mistakes = bucket.value.mistakes.filter((id) => id !== questionId)
    } else {
      bucket.value.mistakes = [questionId, ...bucket.value.mistakes]
    }
  }

  function setMastery(questionId: number, level: MasteryLevel) {
    bucket.value.mastery = {
      ...bucket.value.mastery,
      [questionId]: level,
    }
  }

  function setNote(questionId: number, content: string) {
    const trimmed = content.trim()
    const nextNotes = { ...bucket.value.notes }
    if (!trimmed) {
      delete nextNotes[questionId]
    } else {
      nextNotes[questionId] = content
    }
    bucket.value.notes = nextNotes
  }

  function recordOrder(order: LocalOrderRecord) {
    const filtered = bucket.value.orders.filter((item) => item.orderNo !== order.orderNo)
    bucket.value.orders = [order, ...filtered].slice(0, 20)
  }

  function updateStudyTarget(partial: Partial<StudyTarget>) {
    bucket.value.target = {
      ...bucket.value.target,
      ...partial,
    }
  }

  return {
    bucket,
    favoriteSet,
    mistakeSet,
    toggleFavorite,
    toggleMistake,
    setMastery,
    setNote,
    recordOrder,
    updateStudyTarget,
  }
})
