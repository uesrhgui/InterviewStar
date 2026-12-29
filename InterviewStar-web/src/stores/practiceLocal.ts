import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { getQuestion } from '@/api/questions'
import { useAuthStore } from './auth'

export type MasteryLevel = 'unseen' | 'mastered' | 'fuzzy' | 'review'

export interface LocalQuestionMeta {
  title: string
  difficulty?: string
  questionType?: string
  bankId?: number
}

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
  questionMeta: Record<number, LocalQuestionMeta>
  orders: LocalOrderRecord[]
  target: StudyTarget
}

const DEFAULT_BUCKET: UserLocalBucket = {
  favorites: [],
  mistakes: [],
  mastery: {},
  notes: {},
  questionMeta: {},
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
      questionMeta:
        parsed.questionMeta && typeof parsed.questionMeta === 'object' ? parsed.questionMeta : {},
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
  const hydratingIds = new Set<number>()

  function cacheQuestionMeta(questionId: number, meta: LocalQuestionMeta) {
    if (!questionId || !meta.title?.trim()) return
    const prev = bucket.value.questionMeta[questionId]
    bucket.value.questionMeta = {
      ...bucket.value.questionMeta,
      [questionId]: {
        title: meta.title.trim(),
        difficulty: meta.difficulty ?? prev?.difficulty,
        questionType: meta.questionType ?? prev?.questionType,
        bankId: meta.bankId ?? prev?.bankId,
      },
    }
  }

  function toggleFavorite(questionId: number, meta?: LocalQuestionMeta) {
    if (meta) cacheQuestionMeta(questionId, meta)
    if (favoriteSet.value.has(questionId)) {
      bucket.value.favorites = bucket.value.favorites.filter((id) => id !== questionId)
    } else {
      bucket.value.favorites = [questionId, ...bucket.value.favorites]
    }
  }

  function toggleMistake(questionId: number, meta?: LocalQuestionMeta) {
    if (meta) cacheQuestionMeta(questionId, meta)
    if (mistakeSet.value.has(questionId)) {
      bucket.value.mistakes = bucket.value.mistakes.filter((id) => id !== questionId)
    } else {
      bucket.value.mistakes = [questionId, ...bucket.value.mistakes]
    }
  }

  async function hydrateMissingQuestionMeta(ids?: number[]): Promise<void> {
    const candidates = ids ?? [...bucket.value.favorites, ...bucket.value.mistakes]
    const missing = Array.from(new Set(candidates)).filter(
      (id) => id > 0 && !bucket.value.questionMeta[id]?.title && !hydratingIds.has(id),
    )
    if (!missing.length) return

    missing.forEach((id) => hydratingIds.add(id))
    try {
      const results = await Promise.allSettled(
        missing.map(async (id) => ({ id, q: await getQuestion(id) })),
      )
      const updates: Record<number, LocalQuestionMeta> = {}
      for (const res of results) {
        if (res.status === 'fulfilled' && res.value.q?.title) {
          updates[res.value.id] = {
            title: res.value.q.title,
            difficulty: res.value.q.difficulty,
            questionType: res.value.q.questionType,
          }
        }
      }
      if (Object.keys(updates).length) {
        bucket.value.questionMeta = {
          ...bucket.value.questionMeta,
          ...updates,
        }
      }
    } finally {
      missing.forEach((id) => hydratingIds.delete(id))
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
    cacheQuestionMeta,
    hydrateMissingQuestionMeta,
    toggleFavorite,
    toggleMistake,
    setMastery,
    setNote,
    recordOrder,
    updateStudyTarget,
  }
})
