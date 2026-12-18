import { computed, ref, shallowRef } from 'vue'
import { defineStore } from 'pinia'
import { adminApi } from '../api/admin'
import { ApiError, errorMessage, expiredMessage, permissionError } from '../api/client'
import type { AdminInfo, LoginInput } from '../api/types'
import { useMock } from '../config'

interface Session {
  token: string
  adminId: string
  role: 2
  terminal: 'admin'
}

const storageKey = useMock ? 'classfit:web:mock-session' : 'classfit:web:session'

function isAdminSession(value: unknown): value is Session {
  if (!value || typeof value !== 'object') return false
  const candidate = value as Partial<Session>
  return candidate.role === 2 && candidate.terminal === 'admin'
    && typeof candidate.adminId === 'string' && candidate.adminId.length > 0
    && typeof candidate.token === 'string' && candidate.token.length > 0
}

function readSession(): Session | null {
  const saved = sessionStorage.getItem(storageKey)
  if (saved === null) return null
  try {
    const parsed: unknown = JSON.parse(saved)
    if (isAdminSession(parsed)) return parsed
  } catch {
    // Ignore malformed saved state and require a fresh sign-in.
  }
  sessionStorage.removeItem(storageKey)
  return null
}

export const useSessionStore = defineStore('session', () => {
  const session = shallowRef<Session | null>(readSession())
  const admin = shallowRef<AdminInfo | null>(null)
  const notice = ref('')
  const authenticated = computed(() => Boolean(admin.value && session.value))
  const token = computed(() => authenticated.value ? session.value?.token : undefined)
  let restoring: Promise<void> | undefined

  function can(permission: string): boolean {
    return admin.value?.permissions.includes(permission) ?? false
  }

  function clear(message = '') {
    session.value = null
    admin.value = null
    sessionStorage.removeItem(storageKey)
    notice.value = message
  }

  function expire(expiredToken: string): boolean {
    if (expiredToken !== session.value?.token) return false
    clear(expiredMessage)
    return true
  }

  async function verify(candidate: Session) {
    const info = await adminApi.info(candidate.token)
    if (info?.role !== 2 || info.id !== candidate.adminId || !Array.isArray(info.permissions)) {
      throw new ApiError(1002, permissionError)
    }
    return info
  }

  async function restore(candidate: Session) {
    try {
      const info = await verify(candidate)
      if (session.value === candidate) admin.value = info
    } catch (error) {
      if (session.value === candidate) clear(errorMessage(error))
    }
  }

  async function ensureVerified() {
    if (!session.value || admin.value) return
    restoring ??= restore(session.value).finally(() => { restoring = undefined })
    await restoring
  }

  async function login(input: LoginInput) {
    notice.value = ''
    const result = await adminApi.login(input)
    if (!isAdminSession(result)) throw new ApiError(1002, permissionError)
    const candidate: Session = {
      token: result.token, adminId: result.adminId, role: result.role, terminal: result.terminal,
    }
    try {
      const info = await verify(candidate)
      sessionStorage.setItem(storageKey, JSON.stringify(candidate))
      session.value = candidate
      admin.value = info
    } catch (error) {
      // A token issued during sign-in must not be kept if identity verification failed.
      await adminApi.logout(candidate.token).catch(() => {})
      throw error
    }
  }

  async function logout() {
    const current = session.value
    if (!current) return
    try {
      await adminApi.logout(current.token)
      if (session.value === current) clear()
    } catch (error) {
      if (session.value === current) clear(errorMessage(error) + ' 本地会话已退出。')
    }
  }

  return { admin, notice, authenticated, token, can, expire, ensureVerified, login, logout }
})
