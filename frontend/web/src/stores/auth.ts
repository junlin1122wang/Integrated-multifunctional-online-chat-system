import { defineStore } from 'pinia'
import { clearToken, readToken, saveToken } from '../lib/api'
import type { AuthPayload, AuthUser } from '../types'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: readToken() as string | null,
    user: null as AuthUser | null,
  }),
  actions: {
    hydrate() {
      this.token = readToken()
    },
    applyAuth(payload: AuthPayload) {
      this.token = payload.token
      this.user = payload.user
      saveToken(payload.token)
    },
    setUser(user: AuthUser) {
      this.user = user
    },
    logout() {
      this.token = null
      this.user = null
      clearToken()
    },
  },
})
