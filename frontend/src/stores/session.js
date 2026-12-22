import { defineStore } from 'pinia'
import { api, storedToken, storeToken } from '../api/client'

export const roleHome = { ADMIN: '/admin/dashboard', TECHNICIAN: '/technician/dashboard', USER: '/growth' }
export const roleNames = { ADMIN: '管理员', TECHNICIAN: '种植技术员', USER: '普通用户' }

export const useSession = defineStore('session', {
  state: () => ({ user: null, avatarUrl: '' }),
  actions: {
    async establish(identifier, password) {
      const result = await api.post('/auth/login', { identifier, password }, { omitToken: true })
      storeToken(result.token)
      await this.applyUser(result.user)
    },
    async restore() {
      if (!storedToken() || this.user) return
      try { await this.applyUser(await api.get('/auth/session')) } catch { this.clear() }
    },
    async applyUser(user) {
      const reload = !this.user || this.user.id !== user.id || this.user.avatarVersion !== user.avatarVersion
      this.user = user
      if (!reload) return
      this.releaseAvatar()
      if (!user.hasAvatar || user.mustChangePassword) return
      try {
        const blob = await api.get('/me/avatar', { responseType: 'blob' })
        if (this.user?.id === user.id && this.user?.avatarVersion === user.avatarVersion) {
          this.avatarUrl = URL.createObjectURL(blob)
        }
      } catch { /* the initials remain available when an image cannot be loaded */ }
    },
    async logout() {
      await api.post('/auth/logout')
      this.clear()
    },
    releaseAvatar() {
      if (this.avatarUrl) URL.revokeObjectURL(this.avatarUrl)
      this.avatarUrl = ''
    },
    clear() {
      storeToken(null)
      this.user = null
      this.releaseAvatar()
    },
  },
})
