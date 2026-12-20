/**
 * 角色权限、权限字典与登录日志的接口类型。
 *
 * 字段名对齐后端实现（AdminController / SysRole / SysPermission / LoginLog），
 * 不使用文档里的示意命名，避免联调时出现「前端 ip、后端 ipAddress」这类错位。
 *
 * 角色实体复用甲在 ./types.ts 里定义的 AdminRole（同属后端 SysRole），
 * 这里只做别名与新类型，不重复声明，防止两处定义漂移。
 */
import type { AdminRole } from './types'

/** 后端 SysRole 实体（id / roleCode / roleName / description / status） */
export type SysRole = AdminRole

/** 角色列表行：角色实体 + 汇总统计 */
export interface AdminRoleSummary extends AdminRole {
  /** 已授权限数（SYSTEM_ADMIN 为全量 20） */
  permissionCount: number
  /**
   * 绑定该角色的用户数。
   * 后端尚未提供 `/admin/roles/summary` 时无法统计，前端用 null 表示「未知」，
   * 不伪造 0，也不为每个角色额外翻页查用户。
   */
  userCount: number | null
}

/** 后端 SysPermission：权限字典一行 */
export interface SysPermission {
  id: number
  /** 权限码，如 study-plan:view / admin:role:update */
  permCode: string
  /** 中文名，如「查看学习计划」 */
  permName: string
  /** MENU / BUTTON / API */
  permType: string
  parentId: number
  /** 后端可能为 null（当前种子均为 null） */
  path?: string | null
  /** 后端排序号（历史数据存在交叉/旧排序，仅用于同模块内展示顺序，不用于分组） */
  sort: number
}

/** 新建权限点请求体（permCode 创建后不可改） */
export interface PermissionCreatePayload {
  permCode: string
  permName: string
  permType: string
  parentId: number | null
  path: string | null
  sort: number | null
}

/** 编辑权限点请求体：不包含 permCode */
export type PermissionUpdatePayload = Omit<PermissionCreatePayload, 'permCode'>

/** 后端 LoginLog：登录日志一行（只增不改） */
export interface AdminLoginLog {
  id: number
  userId?: number | null
  account: string
  /** 1 成功 / 0 失败（后端是 Integer，不是 boolean） */
  success: number
  ipAddress: string
  userAgent: string
  /** 失败原因，成功记录为 null */
  failureReason?: string | null
  /** 后端 LocalDateTime，JSON 形如 2026-11-21T10:20:30 */
  createTime: string
}

/** 新建角色请求体 */
export interface RoleCreatePayload {
  roleCode: string
  roleName: string
  description: string
}

/** 编辑角色请求体：只允许改名称与描述，roleCode 不可改 */
export interface RoleUpdatePayload {
  roleName: string
  description: string
}

/** 登录日志查询参数 */
export interface AdminLoginLogQuery {
  account?: string
  limit?: number
}

/**
 * 后端 AuditLogRecord：操作审计一行（只增不改）。
 *
 * beforeJson / afterJson 对应数据库 JSON 列，后端字段类型为 Object，
 * 序列化后可能是对象也可能是字符串，前端按 unknown 接收后再统一格式化。
 */
export interface AdminAuditLog {
  id: number
  userId?: number | null
  /** 模块标识，取值来自 @AuditLog 注解，如 admin / knowledge / file */
  module: string
  /** 动作标识，如 ASSIGN_PERMISSIONS / REINDEX_VECTOR */
  action: string
  resourceType?: string | null
  resourceId?: string | null
  /** 与运行日志中的 requestId 一致，可用于跨「审计记录」与「文本日志」对照 */
  requestId?: string | null
  ipAddress?: string | null
  /**
   * 变更前快照：只有标注了 captureBefore 的接口（后台用户/角色/权限点的按主键更新）
   * 才会采集，形如 { status: 1, nickname: "..." }；敏感列不入快照。
   * 有值意味着这条记录可以用来「按日志恢复」。
   */
  beforeJson?: unknown
  /** 返回体摘要，后端截断 8KB */
  afterJson?: unknown
  /** 后端 LocalDateTime，JSON 形如 2026-11-21T10:20:30 */
  createTime: string
}

/** 操作审计查询参数（参数名与后端 page_num / page_size 对齐） */
export interface AdminAuditLogQuery {
  module?: string
  action?: string
  resourceType?: string
  resourceId?: string
  requestId?: string
  page_num?: number
  page_size?: number
}

/** 按审计日志恢复的返回体：回滚了哪一行、哪些列 */
export interface AdminAuditRestoreResult {
  auditId: number
  resourceType?: string | null
  resourceId?: string | null
  restoredColumns: string[]
}

/** 数据库驱动菜单节点。children 由当前用户的权限过滤后生成。 */
export interface MenuNode {
  id: number
  parentId: number | null
  menuKey: string
  title: string
  path: string | null
  component: string | null
  icon: string | null
  menuType: 'MENU' | 'GROUP'
  permissionCodes: string | null
  scope: 'USER' | 'ADMIN'
  sortNo: number
  children: MenuNode[]
}

export interface SysMenuRecord extends Omit<MenuNode, 'children'> {
  visible: number
  status: number
  deleted: number
  createTime?: string
  updateTime?: string
}

export interface MenuPayload {
  parentId: number | null
  menuKey: string
  title: string
  path: string | null
  component: string | null
  icon: string | null
  menuType: 'MENU' | 'GROUP'
  permissionCodes: string | null
  scope: 'USER' | 'ADMIN'
  sortNo: number
  visible: number
  status: number
}

export interface SysDictType {
  id: number
  dictType: string
  dictName: string
  status: number
  remark: string | null
  deleted: number
  createTime?: string
  updateTime?: string
}

export interface DictTypePayload {
  dictType: string
  dictName: string
  status: number
  remark: string | null
}

export interface SysDictItem {
  id: number
  dictType: string
  dictLabel: string
  dictValue: string
  tagType: string | null
  sortNo: number
  status: number
  remark: string | null
  deleted: number
  createTime?: string
  updateTime?: string
}

export interface DictItemPayload {
  dictType: string
  dictLabel: string
  dictValue: string
  tagType: string | null
  sortNo: number
  status: number
  remark: string | null
}
