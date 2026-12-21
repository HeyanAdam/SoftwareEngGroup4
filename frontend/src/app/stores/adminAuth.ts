import { defineStore } from 'pinia'
import { adminAuthGet, adminAuthPost, ADMIN_TOKEN_STORAGE_KEY } from '../../shared/api/request'
import type { CurrentUser, LoginResult } from '../../shared/types/auth'

interface AdminAuthState {
  token: string | null
  userId: number | null
  username: string | null
  nickname: string | null
  roles: string[]
  permissions: string[]
  /** 后端判定：是否可进入后台控制台（任意 admin:* 或任一后台菜单所需权限，如 kb:view） */
  adminAccess: boolean
}

/**
 * 后台登录态：与学生端 auth Store 隔离（令牌分别存 sa_admin_token / sa_token）。
 * token 存 sa_admin_token，请求走 adminAuthGet / adminAuthPost（/api/v1/auth 前缀 + 后台 token）。
 */
export const useAdminAuthStore = defineStore('adminAuth', {
  state: (): AdminAuthState => ({
    token: localStorage.getItem(ADMIN_TOKEN_STORAGE_KEY),
    userId: null,
    username: null,
    nickname: null,
    roles: [],
    permissions: [],
    adminAccess: false,
  }),

  actions: {
    /** 登录成功后写入后台登录态与权限快照 */
    setLoginResult(result: LoginResult): void {
      this.token = result.token
      localStorage.setItem(ADMIN_TOKEN_STORAGE_KEY, result.token)
      this.userId = result.user_id
      this.username = result.username
      this.nickname = result.nickname
      this.roles = result.roles ?? []
      this.permissions = result.permissions ?? []
      this.adminAccess = result.admin_access === true
    },

    /** 仅有 token 时先写入（后续 loadCurrentUser 补齐用户信息） */
    setToken(token: string): void {
      this.token = token
      localStorage.setItem(ADMIN_TOKEN_STORAGE_KEY, token)
    },

    /** 刷新恢复登录态：走后台认证实例拉 /auth/me */
    async loadCurrentUser(): Promise<void> {
      if (!this.token) return
      const user = await adminAuthGet<CurrentUser>('/auth/me')
      this.setCurrentUser(user)
    },

    /** 写入当前用户（来自 /auth/me） */
    setCurrentUser(user: CurrentUser): void {
      this.userId = user.user_id
      this.username = user.username
      this.nickname = user.nickname
      this.roles = user.roles ?? []
      this.permissions = user.permissions ?? []
      this.adminAccess = user.admin_access === true
    },

    /** 退出后台：尽力调 /auth/logout，无论成败都清后台状态 */
    async logout(): Promise<void> {
      try {
        if (this.token) {
          await adminAuthPost<null>('/auth/logout')
        }
      } catch {
        // 退出失败也要清理本地状态
      } finally {
        this.clearAuth()
      }
    },

    /** 只清后台登录态与 sa_admin_token，不动学生会话 */
    clearAuth(): void {
      this.token = null
      this.userId = null
      this.username = null
      this.nickname = null
      this.roles = []
      this.permissions = []
      this.adminAccess = false
      localStorage.removeItem(ADMIN_TOKEN_STORAGE_KEY)
    },

    /** 是否拥有某后台权限码 */
    hasPermission(permissionCode: string): boolean {
      return this.permissions.includes(permissionCode)
    },

    /**
     * 是否能进后台：以后端下发的 admin_access 为准。
     * 兼容兜底：旧后端没有该字段时退回「任意 admin:* 权限」判断。
     */
    hasAnyAdminPermission(): boolean {
      return this.adminAccess || this.permissions.some((code) => code.startsWith('admin:'))
    },
  },
})
