import { ref, watch } from 'vue'
import { defineStore } from 'pinia'
import {
  getPracticeSummary,
  getQuestionPractice,
  queryPracticeStates,
  updateQuestionPractice,
} from '@/api/practice'
import type {
  PracticeMasteryCode,
  PracticeSummary,
  QuestionPracticeDetail,
  QuestionPracticeState,
  QuestionPracticeUpdateInput,
} from '@/api/types'
import { useAuthStore } from './auth'

const EMPTY_SUMMARY: PracticeSummary = {
  masteredCount: 0,
  fuzzyCount: 0,
  reviewCount: 0,
  favoriteCount: 0,
  mistakeCount: 0,
  noteCount: 0,
}

interface LegacyLocalBucket {
  favorites?: number[]
  mistakes?: number[]
  mastery?: Record<string, string>
  notes?: Record<string, string>
}

function defaultStateFor(questionId: number): QuestionPracticeState {
  return {
    questionId,
    favorited: false,
    mistake: false,
    mastery: 'UNSEEN',
    hasNote: false,
    updatedAt: null,
  }
}

function normalizeMasteryCode(raw?: string | null): PracticeMasteryCode {
  const upper = (raw || '').trim().toUpperCase()
  if (upper === 'MASTERED' || upper === 'FUZZY' || upper === 'REVIEW') {
    return upper
  }
  return 'UNSEEN'
}

export const usePracticeStore = defineStore('practice', () => {
  const auth = useAuthStore()

  const summary = ref<PracticeSummary>({ ...EMPTY_SUMMARY })
  const statesByQuestion = ref<Record<number, QuestionPracticeState>>({})
  const notesByQuestion = ref<Record<number, string>>({})
  let migrationPromise: Promise<void> | null = null

  watch(
    () => auth.user?.id,
    () => {
      summary.value = { ...EMPTY_SUMMARY }
      statesByQuestion.value = {}
      notesByQuestion.value = {}
      migrationPromise = null
    },
  )

  function stateOf(questionId: number): QuestionPracticeState {
    return statesByQuestion.value[questionId] ?? defaultStateFor(questionId)
  }

  function isFavorited(questionId: number): boolean {
    return Boolean(statesByQuestion.value[questionId]?.favorited)
  }

  function isMistake(questionId: number): boolean {
    return Boolean(statesByQuestion.value[questionId]?.mistake)
  }

  function masteryOf(questionId: number): PracticeMasteryCode {
    return statesByQuestion.value[questionId]?.mastery ?? 'UNSEEN'
  }

  function hasNote(questionId: number): boolean {
    return Boolean(statesByQuestion.value[questionId]?.hasNote)
  }

  function applyServerState(state: QuestionPracticeState) {
    if (!state || typeof state.questionId !== 'number') return
    statesByQuestion.value = {
      ...statesByQuestion.value,
      [state.questionId]: {
        questionId: state.questionId,
        favorited: Boolean(state.favorited),
        mistake: Boolean(state.mistake),
        mastery: normalizeMasteryCode(state.mastery),
        hasNote: Boolean(state.hasNote),
        updatedAt: state.updatedAt ?? null,
      },
    }
  }

  function applyServerDetail(detail: QuestionPracticeDetail) {
    if (!detail || typeof detail.questionId !== 'number') return
    applyServerState(detail)
    notesByQuestion.value = {
      ...notesByQuestion.value,
      [detail.questionId]: typeof detail.noteContent === 'string' ? detail.noteContent : '',
    }
  }

  async function migrateLegacyLocalIfNeeded(): Promise<void> {
    const userId = auth.user?.id
    if (!userId) return
    const migratedKey = `is_practice_migrated_v1_${userId}`
    const legacyKey = `is_practice_local_v1_${userId}`

    try {
      if (localStorage.getItem(migratedKey) === '1') return
    } catch {
      return
    }

    if (migrationPromise) {
      await migrationPromise
      return
    }

    migrationPromise = (async () => {
      try {
        const raw = localStorage.getItem(legacyKey)
        if (!raw) {
          localStorage.setItem(migratedKey, '1')
          return
        }
        const parsed = JSON.parse(raw) as LegacyLocalBucket
        const favSet = new Set(Array.isArray(parsed.favorites) ? parsed.favorites : [])
        const misSet = new Set(Array.isArray(parsed.mistakes) ? parsed.mistakes : [])
        const masteryMap =
          parsed.mastery && typeof parsed.mastery === 'object' ? parsed.mastery : {}
        const notesMap = parsed.notes && typeof parsed.notes === 'object' ? parsed.notes : {}

        const allIds = new Set<number>()
        favSet.forEach((id) => {
          if (Number(id) > 0) allIds.add(Number(id))
        })
        misSet.forEach((id) => {
          if (Number(id) > 0) allIds.add(Number(id))
        })
        Object.keys(masteryMap).forEach((k) => {
          const id = Number(k)
          if (id > 0 && normalizeMasteryCode(masteryMap[k]) !== 'UNSEEN') {
            allIds.add(id)
          }
        })
        Object.keys(notesMap).forEach((k) => {
          const id = Number(k)
          if (id > 0 && notesMap[k]?.trim()) {
            allIds.add(id)
          }
        })

        if (allIds.size > 0) {
          await Promise.allSettled(
            Array.from(allIds).map((qId) => {
              const payload: QuestionPracticeUpdateInput = {}
              if (favSet.has(qId)) payload.favorited = true
              if (misSet.has(qId)) payload.mistake = true
              const code = normalizeMasteryCode(masteryMap[String(qId)])
              if (code !== 'UNSEEN') payload.mastery = code
              const note = notesMap[String(qId)]
              if (note && note.trim()) payload.noteContent = note
              return updateQuestionPractice(qId, payload).then((saved) => {
                if (saved && typeof saved.questionId === 'number') {
                  applyServerDetail(saved)
                }
              })
            }),
          )
        }

        localStorage.setItem(migratedKey, '1')
        const remaining = { ...(parsed as Record<string, unknown>) }
        delete remaining.favorites
        delete remaining.mistakes
        delete remaining.mastery
        delete remaining.notes
        delete remaining.questionMeta
        delete remaining.orders
        if (Object.keys(remaining).length === 0) {
          localStorage.removeItem(legacyKey)
        } else {
          localStorage.setItem(legacyKey, JSON.stringify(remaining))
        }
      } catch {
        // 静默忽略解析或配额异常，不阻塞页面主链路
      } finally {
        migrationPromise = null
      }
    })()

    await migrationPromise
  }

  async function refreshSummary(): Promise<PracticeSummary> {
    await migrateLegacyLocalIfNeeded()
    const res = await getPracticeSummary()
    if (res && typeof res === 'object' && typeof res.masteredCount === 'number') {
      summary.value = {
        masteredCount: res.masteredCount ?? 0,
        fuzzyCount: res.fuzzyCount ?? 0,
        reviewCount: res.reviewCount ?? 0,
        favoriteCount: res.favoriteCount ?? 0,
        mistakeCount: res.mistakeCount ?? 0,
        noteCount: res.noteCount ?? 0,
      }
    }
    return summary.value
  }

  async function loadBatchStates(questionIds: number[]): Promise<void> {
    await migrateLegacyLocalIfNeeded()
    const valid = Array.from(new Set(questionIds.filter((id) => Number.isFinite(id) && id > 0)))
    if (!valid.length) return

    for (let i = 0; i < valid.length; i += 200) {
      const chunk = valid.slice(i, i + 200)
      const list = await queryPracticeStates(chunk)
      if (Array.isArray(list)) {
        for (const item of list) {
          applyServerState(item)
        }
      }
    }
  }

  async function loadQuestionDetail(questionId: number): Promise<QuestionPracticeDetail> {
    await migrateLegacyLocalIfNeeded()
    const res = await getQuestionPractice(questionId)
    if (res && typeof res === 'object' && typeof res.questionId === 'number') {
      applyServerDetail(res)
      return res
    }
    return {
      ...stateOf(questionId),
      noteContent: notesByQuestion.value[questionId] ?? '',
    }
  }

  async function patchQuestion(
    questionId: number,
    payload: QuestionPracticeUpdateInput,
  ): Promise<QuestionPracticeDetail> {
    const prev = stateOf(questionId)
    const prevNote = notesByQuestion.value[questionId] ?? ''
    const nextFavorited = payload.favorited ?? prev.favorited
    const nextMistake = payload.mistake ?? prev.mistake
    const nextMastery = payload.mastery ?? prev.mastery
    const nextNote = payload.noteContent !== undefined ? payload.noteContent : prevNote
    const nextHasNote =
      payload.noteContent !== undefined ? Boolean(payload.noteContent.trim()) : prev.hasNote

    statesByQuestion.value = {
      ...statesByQuestion.value,
      [questionId]: {
        questionId,
        favorited: nextFavorited,
        mistake: nextMistake,
        mastery: nextMastery,
        hasNote: nextHasNote,
        updatedAt: prev.updatedAt,
      },
    }
    if (payload.noteContent !== undefined) {
      notesByQuestion.value = {
        ...notesByQuestion.value,
        [questionId]: nextNote,
      }
    }

    try {
      const saved = await updateQuestionPractice(questionId, payload)
      if (saved && typeof saved === 'object' && typeof saved.questionId === 'number') {
        applyServerDetail(saved)
        return saved
      }
      return {
        ...stateOf(questionId),
        noteContent: notesByQuestion.value[questionId] ?? '',
      }
    } catch (error) {
      statesByQuestion.value = {
        ...statesByQuestion.value,
        [questionId]: prev,
      }
      notesByQuestion.value = {
        ...notesByQuestion.value,
        [questionId]: prevNote,
      }
      throw error
    }
  }

  async function toggleFavorite(questionId: number): Promise<boolean> {
    const next = !isFavorited(questionId)
    await patchQuestion(questionId, { favorited: next })
    summary.value = {
      ...summary.value,
      favoriteCount: Math.max(0, summary.value.favoriteCount + (next ? 1 : -1)),
    }
    return next
  }

  async function toggleMistake(questionId: number): Promise<boolean> {
    const next = !isMistake(questionId)
    await patchQuestion(questionId, { mistake: next })
    summary.value = {
      ...summary.value,
      mistakeCount: Math.max(0, summary.value.mistakeCount + (next ? 1 : -1)),
    }
    return next
  }

  async function setMastery(
    questionId: number,
    mastery: PracticeMasteryCode,
  ): Promise<PracticeMasteryCode> {
    const prevMastery = masteryOf(questionId)
    const nextMastery = prevMastery === mastery ? 'UNSEEN' : mastery
    await patchQuestion(questionId, { mastery: nextMastery })

    const nextSummary = { ...summary.value }
    if (prevMastery === 'MASTERED') nextSummary.masteredCount = Math.max(0, nextSummary.masteredCount - 1)
    if (prevMastery === 'FUZZY') nextSummary.fuzzyCount = Math.max(0, nextSummary.fuzzyCount - 1)
    if (prevMastery === 'REVIEW') nextSummary.reviewCount = Math.max(0, nextSummary.reviewCount - 1)
    if (nextMastery === 'MASTERED') nextSummary.masteredCount += 1
    if (nextMastery === 'FUZZY') nextSummary.fuzzyCount += 1
    if (nextMastery === 'REVIEW') nextSummary.reviewCount += 1
    summary.value = nextSummary
    return nextMastery
  }

  async function saveNote(questionId: number, noteContent: string): Promise<void> {
    const hadNote = hasNote(questionId)
    await patchQuestion(questionId, { noteContent })
    const nowHasNote = Boolean(noteContent.trim())
    if (hadNote !== nowHasNote) {
      summary.value = {
        ...summary.value,
        noteCount: Math.max(0, summary.value.noteCount + (nowHasNote ? 1 : -1)),
      }
    }
  }

  return {
    summary,
    statesByQuestion,
    notesByQuestion,
    stateOf,
    isFavorited,
    isMistake,
    masteryOf,
    hasNote,
    migrateLegacyLocalIfNeeded,
    refreshSummary,
    loadBatchStates,
    loadQuestionDetail,
    toggleFavorite,
    toggleMistake,
    setMastery,
    saveNote,
  }
})
