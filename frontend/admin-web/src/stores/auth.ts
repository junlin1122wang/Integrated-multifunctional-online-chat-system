import { defineStore } from 'pinia'
import { clearToken, readToken, saveToken } from '../lib/api'
import type { AuthPayload } from '../types'

export const useAdminAuthStore = defineStore('admin-auth', {
  state: () => ({
    token: readToken() as string | null,
    user: null as AuthPayload['user'] | null,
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
    logout() {
      this.token = null
      this.user = null
      clearToken()
    },
  },
})
