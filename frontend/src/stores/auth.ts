import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { configureApi } from '@/api/client'
import { login as apiLogin } from '@/api/endpoints'

const STORAGE_KEY = 'lr.auth'

export type Role = 'owner' | 'member'

interface Stored {
  token: string
  expiresAt: string
}

/** 解码 JWT 载荷(不校验签名,签名由服务器校验;这里只用于界面显示)。 */
function decodeRole(token: string): Role | null {
  try {
    const payload = token.split('.')[1]
    const json = atob(payload.replace(/-/g, '+').replace(/_/g, '/'))
    const role = (JSON.parse(json) as { role?: string }).role
    return role === 'owner' || role === 'member' ? role : null
  } catch {
    return null
  }
}

function load(): Stored | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const s = JSON.parse(raw) as Stored
    return new Date(s.expiresAt).getTime() > Date.now() ? s : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', () => {
  const stored = load()
  const token = ref<string | null>(stored?.token ?? null)
  const expiresAt = ref<string | null>(stored?.expiresAt ?? null)

  const role = computed<Role | null>(() => (token.value ? decodeRole(token.value) : null))
  const isLoggedIn = computed(() => token.value !== null && role.value !== null)
  const isOwner = computed(() => role.value === 'owner')

  function clear(): void {
    token.value = null
    expiresAt.value = null
    localStorage.removeItem(STORAGE_KEY)
  }

  async function login(username: string, password: string): Promise<void> {
    const res = await apiLogin(username, password)
    token.value = res.token
    expiresAt.value = res.expiresAt
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ token: res.token, expiresAt: res.expiresAt }))
  }

  configureApi({ token: () => token.value, onUnauthorized: clear })

  return { token, role, isLoggedIn, isOwner, login, logout: clear }
})
