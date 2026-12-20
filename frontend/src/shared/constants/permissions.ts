/**
 * 角色与权限码常量
 * 来源：《权限表.md》（P2 交付，20 条权限码 / 4 个角色码）
 * 2026-11 增量：按《契约_学习计划推荐通知前后端共同契约》2.1 新增 4 条推荐/通知权限码（共 24 条）
 * 2026-12 增量：按《数字人_数据表设计与建表规范》V28 新增 2 条数字人权限码（共 26 条）
 * 2026-12 增量：按《契约_今日页与三条业务线_V1.0》§8 新增 10 条今日页/三条业务线权限码（共 36 条）
 * 2026-12 运维增量：新增 mq:manage 死信重放权限（共 37 条）
 * 2026-12 日志技术增量：新增 audit:view / audit:restore 操作审计与按日志恢复权限（共 39 条）
 * 规则：前端只允许用权限码判断显隐，禁止按角色名硬编码控制界面
 */

/** 角色码（后端 sys_role.role_code，全大写） */
export const ROLES = {
  SYSTEM_ADMIN: 'SYSTEM_ADMIN',
  CONTENT_OPERATOR: 'CONTENT_OPERATOR',
  DATA_AUDITOR: 'DATA_AUDITOR',
  STUDENT: 'STUDENT',
} as const

export type RoleCode = (typeof ROLES)[keyof typeof ROLES]

/** 权限码（39 条，格式 module:action） */
export const PERMISSIONS = {
  PERSONA_VIEW: 'persona:view',
  PERSONA_UPDATE: 'persona:update',
  TODAY_VIEW: 'today:view',
  KNOWLEDGE_STATE_VIEW: 'knowledge-state:view',
  MOCK_VIEW: 'mock:view',
  MOCK_CREATE: 'mock:create',
  INTERVIEW_VIEW: 'interview:view',
  INTERVIEW_CREATE: 'interview:create',
  SCHOOL_VIEW: 'school:view',
  NOTICE_VIEW: 'notice:view',
  SCHOOL_MANAGE: 'school:manage',
  NOTICE_PUBLISH: 'notice:publish',
  STUDY_PLAN_VIEW: 'study-plan:view',
  STUDY_PLAN_CREATE: 'study-plan:create',
  STUDY_PLAN_UPDATE: 'study-plan:update',
  STUDY_TASK_UPDATE: 'study-task:update',
  RECOMMENDATION_VIEW: 'recommendation:view',
  RECOMMENDATION_UPDATE: 'recommendation:update',
  NOTIFICATION_VIEW: 'notification:view',
  NOTIFICATION_UPDATE: 'notification:update',
  QUESTION_VIEW: 'question:view',
  FILE_VIEW: 'file:view',
  FILE_UPLOAD: 'file:upload',
  FILE_DOWNLOAD: 'file:download',
  FILE_DELETE: 'file:delete',
  KB_VIEW: 'kb:view',
  KB_CREATE: 'kb:create',
  KB_DELETE: 'kb:delete',
  DOC_UPLOAD: 'doc:upload',
  DOC_DELETE: 'doc:delete',
  CHAT_SEND: 'chat:send',
  ADMIN_USER_LIST: 'admin:user:list',
  ADMIN_USER_UPDATE: 'admin:user:update',
  ADMIN_ROLE_LIST: 'admin:role:list',
  ADMIN_ROLE_UPDATE: 'admin:role:update',
  ADMIN_VECTOR_MANAGE: 'admin:vector:manage',
  MQ_MANAGE: 'mq:manage',
  AUDIT_VIEW: 'audit:view',
  AUDIT_RESTORE: 'audit:restore',
} as const

export type PermissionCode = (typeof PERMISSIONS)[keyof typeof PERMISSIONS]
