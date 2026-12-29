import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { addSignIn, getSignInDays } from '@/api/auth'
import { useAuthStore } from './auth'

export function getTodayDayOfYear(now = new Date()): number {
  const utcToday = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate())
  const utcYearZero = Date.UTC(now.getFullYear(), 0, 0)
  return Math.round((utcToday - utcYearZero) / 86_400_000)
}

export const useSignInStore = defineStore('signIn', () => {
  const auth = useAuthStore()

  const daysByYear = ref<Record<number, number[]>>({})
  const loadedYears = ref<Record<number, boolean>>({})
  const loadingYears = ref<Record<number, boolean>>({})
  const signingIn = ref(false)

  const inFlight = new Map<number, Promise<number[]>>()

  const currentYear = computed(() => new Date().getFullYear())
  const currentYearDays = computed(() => daysByYear.value[currentYear.value] ?? [])
  const loadingCurrentYear = computed(() => Boolean(loadingYears.value[currentYear.value]))
  const signedToday = computed(() => currentYearDays.value.includes(getTodayDayOfYear()))

  function daysForYear(year: number): number[] {
    return daysByYear.value[year] ?? []
  }

  function reset() {
    daysByYear.value = {}
    loadedYears.value = {}
    loadingYears.value = {}
    signingIn.value = false
    inFlight.clear()
  }

  watch(
    () => `${auth.token ?? ''}:${auth.user?.id ?? ''}`,
    (nextKey, prevKey) => {
      if (nextKey !== prevKey) {
        reset()
      }
    },
  )

  async function ensureYearLoaded(year = currentYear.value, force = false): Promise<number[]> {
    if (!auth.token) return []
    if (!force && loadedYears.value[year]) {
      return daysByYear.value[year] ?? []
    }

    const existing = inFlight.get(year)
    if (existing && !force) {
      return existing
    }

    const activeToken = auth.token
    loadingYears.value = { ...loadingYears.value, [year]: true }

    const task = getSignInDays(year)
      .then((raw) => {
        const normalized = Array.from(
          new Set((Array.isArray(raw) ? raw : []).filter((d) => Number.isInteger(d) && d >= 1 && d <= 366)),
        ).sort((a, b) => a - b)

        if (auth.token === activeToken) {
          daysByYear.value = { ...daysByYear.value, [year]: normalized }
          loadedYears.value = { ...loadedYears.value, [year]: true }
        }
        return normalized
      })
      .finally(() => {
        inFlight.delete(year)
        if (auth.token === activeToken) {
          loadingYears.value = { ...loadingYears.value, [year]: false }
        }
      })

    inFlight.set(year, task)
    return task
  }

  async function signInToday(): Promise<boolean> {
    if (!auth.token || signedToday.value || signingIn.value) {
      return false
    }

    signingIn.value = true
    const activeToken = auth.token
    try {
      await addSignIn()
      if (auth.token === activeToken) {
        const year = currentYear.value
        const today = getTodayDayOfYear()
        const prev = daysByYear.value[year] ?? []
        const next = prev.includes(today) ? prev : [...prev, today].sort((a, b) => a - b)
        daysByYear.value = { ...daysByYear.value, [year]: next }
        loadedYears.value = { ...loadedYears.value, [year]: true }
      }
      return true
    } finally {
      signingIn.value = false
    }
  }

  return {
    daysByYear,
    loadedYears,
    signingIn,
    currentYear,
    currentYearDays,
    loadingCurrentYear,
    signedToday,
    daysForYear,
    reset,
    ensureYearLoaded,
    signInToday,
  }
})
