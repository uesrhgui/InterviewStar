import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { configureApiAuth } from '@/api/client'
import * as authApi from '@/api/auth'
import type { LoginUser } from '@/api/types'

const TOKEN_STORAGE_KEY = 'is_auth_token'
const USER_STORAGE_KEY = 'is_auth_user'

function readStoredUser(): LoginUser | null {
  try {
    const raw = localStorage.getItem(USER_STORAGE_KEY)
    return raw ? (JSON.parse(raw) as LoginUser) : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string | null>(localStorage.getItem(TOKEN_STORAGE_KEY))
  const user = ref<LoginUser | null>(readStoredUser())
  const hydrating = ref(false)
  const hydratedOnce = ref(false)

  const isAuthenticated = computed(() => Boolean(token.value))
  const isAdmin = computed(() => user.value?.userRole === 'ADMIN')
  const isVip = computed(() => {
    if (isAdmin.value) return true
    const expireAt = user.value?.memberExpireAt
    if (!expireAt) return false
    const time = Date.parse(expireAt)
    return Number.isFinite(time) && time > Date.now()
  })

  const displayName = computed(
    () => user.value?.userName || user.value?.userAccount || (user.value ? `用户 #${user.value.id}` : '访客'),
  )

  function setAuth(nextToken: string, nextUser: LoginUser) {
    token.value = nextToken
    const sanitizedUser: LoginUser = { ...nextUser }
    delete sanitizedUser.token
    user.value = sanitizedUser
    hydratedOnce.value = true
    localStorage.setItem(TOKEN_STORAGE_KEY, nextToken)
    localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(sanitizedUser))
  }

  function setUser(nextUser: LoginUser | null) {
    user.value = nextUser
    hydratedOnce.value = true
    if (nextUser) {
      localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(nextUser))
    } else {
      localStorage.removeItem(USER_STORAGE_KEY)
    }
  }

  function clearAuth() {
    token.value = null
    user.value = null
    hydratedOnce.value = false
    localStorage.removeItem(TOKEN_STORAGE_KEY)
    localStorage.removeItem(USER_STORAGE_KEY)
  }

  async function hydrateUser(force = false): Promise<LoginUser | null> {
    if (!token.value) return null
    if (!force && hydratedOnce.value && user.value) return user.value
    if (hydrating.value) return user.value

    hydrating.value = true
    try {
      const profile = await authApi.getCurrentUser()
      setUser(profile)
      return profile
    } catch {
      return user.value
    } finally {
      hydrating.value = false
    }
  }

  async function loginWithPassword(account: string, password: string): Promise<LoginUser> {
    const loginUser = await authApi.login(account, password)
    if (!loginUser.token) {
      throw new Error('服务端未返回登录令牌')
    }
    setAuth(loginUser.token, loginUser)
    return loginUser
  }

  async function logoutSession() {
    try {
      if (token.value) {
        await authApi.logout()
      }
    } catch {
      // 后端注销失败仍清理本地会话
    } finally {
      clearAuth()
    }
  }

  configureApiAuth({
    getToken: () => token.value,
    onUnauthorized: () => {
      clearAuth()
    },
  })

  return {
    token,
    user,
    hydrating,
    hydratedOnce,
    isAuthenticated,
    isAdmin,
    isVip,
    displayName,
    setAuth,
    setUser,
    clearAuth,
    hydrateUser,
    loginWithPassword,
    logoutSession,
  }
})
