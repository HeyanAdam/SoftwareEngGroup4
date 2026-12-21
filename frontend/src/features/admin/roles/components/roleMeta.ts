/** 内置角色与展示口径（纯函数，便于单测） */

export const SYSTEM_ADMIN_ROLE_CODE = 'SYSTEM_ADMIN'

/** 官方内置角色（与后端 RoleConstants.BUILTIN_ROLES 一致，顺序为后端文档顺序） */
export const BUILTIN_ROLE_CODES = [
  'SYSTEM_ADMIN',
  'STUDENT',
] as const

const BUILTIN_ROLE_SET = new Set<string>(BUILTIN_ROLE_CODES)

/** 内置角色不允许删除 */
export function isBuiltinRole(roleCode: string): boolean {
  return BUILTIN_ROLE_SET.has(roleCode)
}

/** 系统管理员：内置角色，首次创建即全量授权，之后授权可增可减（仅不可删除） */
export function isSystemAdminRole(roleCode: string): boolean {
  return roleCode === SYSTEM_ADMIN_ROLE_CODE
}

/** 绑定人数展示：后端 /admin/roles/summary 直接给数字，这里只负责加单位 */
export function formatUserCount(userCount: number | null | undefined): string {
  return typeof userCount === 'number' ? `${userCount} 人` : '—'
}
