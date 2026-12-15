/**
 * deepLink 共享协议（所有者：组长，见《团队执行契约》4.1）
 *
 * 契约来源：《契约_今日页与三条业务线_V1.0》§3
 * 规则：
 * 1. 后端所有卡片 / 任务 / 推荐 / 错题 / 资料都返回同一个 `DeepLink` 结构；
 * 2. 前端组件只传 `DeepLink`，禁止自己拼 `router.push('/learn/qa?kp=' + id)`；
 * 3. `path` 由后端给，前端只用 `resolveDeepLink()` 做白名单校验后跳转；
 * 4. 校验不过一律回落到首页 `/today`，绝不把非法路径丢进 router（避免 404 和 `javascript:` 注入）。
 *
 * 白名单（契约 §3.1，唯一六种）：
 *   KNOWLEDGE_POINT → knowledgePointId → /learn/qa?kp={id}
 *   QUESTION        → questionId      → /practice/question/{id}
 *   DOCUMENT        → documentId      → /learn/docs?doc={id}
 *   TASK            → taskId           → /today?task={id}
 *   SCHOOL          → schoolMajorId    → /report/schools/{id}
 *   INTERVIEW       → sessionId        → /practice/interview/{id}
 */

/** 契约固定的六种 deepLink 类型，不允许扩展 */
export type DeepLinkType =
  | 'KNOWLEDGE_POINT'
  | 'QUESTION'
  | 'DOCUMENT'
  | 'TASK'
  | 'SCHOOL'
  | 'INTERVIEW'

/** 后端返回的跳转描述（字段名与后端 DTO 逐字一致） */
export interface DeepLink {
  type: DeepLinkType
  /** 只传 ID：知识点 / 题目 / 文档 / 任务 / 院校专业 / 复试会话的主键 */
  id: number
  /** 后端给出的站内路径，前端只做白名单校验，不重新拼接 */
  path: string
  /** 按钮或卡片的展示文案，可缺省 */
  label?: string
}

/** 校验失败时的兜底路径：今日页是学生端默认落地页（契约 §4.3） */
export const DEEPLINK_FALLBACK = '/today'

/** 六种类型清单，供菜单 / 路由 / 测试复用，避免各处手写字符串 */
export const DEEP_LINK_TYPES: readonly DeepLinkType[] = [
  'KNOWLEDGE_POINT',
  'QUESTION',
  'DOCUMENT',
  'TASK',
  'SCHOOL',
  'INTERVIEW',
]

/** 单条路径规则：固定前缀 + ID 出现的位置（路径段或查询参数） */
interface PathRule {
  prefix: string
  /** 'segment' = /prefix/{id}；查询参数形式则填参数名，如 'kp' */
  idIn: 'segment' | string
}

const PATH_RULES: Record<DeepLinkType, PathRule> = {
  KNOWLEDGE_POINT: { prefix: '/learn/qa', idIn: 'kp' },
  QUESTION: { prefix: '/practice/question', idIn: 'segment' },
  DOCUMENT: { prefix: '/learn/docs', idIn: 'doc' },
  TASK: { prefix: '/today', idIn: 'task' },
  SCHOOL: { prefix: '/report/schools', idIn: 'segment' },
  INTERVIEW: { prefix: '/practice/interview', idIn: 'segment' },
}

/** 路径里出现这些字符直接判非法：外部协议、协议相对地址、路径穿越、反斜杠、控制字符、空白 */
const UNSAFE_PATH_PATTERN = /[\\\u0000-\u001f\u007f\s]/

const MAX_PATH_LENGTH = 512

/** 是否六种合法类型之一 */
export function isDeepLinkType(value: unknown): value is DeepLinkType {
  return typeof value === 'string' && (DEEP_LINK_TYPES as readonly string[]).includes(value)
}

/** 只接受正整数 ID：拒绝 0、负数、小数、NaN、字符串数字 */
function isPositiveIntegerId(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value > 0
}

/** 路径段形式：/prefix/{id}，后面只允许再跟 `/`、`?`、`#` 或结束 */
function segmentMatches(path: string, prefix: string, id: number): boolean {
  if (!path.startsWith(`${prefix}/`)) {
    return false
  }
  const rest = path.slice(prefix.length + 1)
  const matched = /^(\d+)(?:$|[/?#])/.exec(rest)
  return matched !== null && Number(matched[1]) === id
}

/** 查询参数形式：?kp=1024、?c=88&kp=1024、?kp=1024&c=88 都算合法 */
function queryMatches(path: string, prefix: string, param: string, id: number): boolean {
  if (!path.startsWith(`${prefix}?`)) {
    return false
  }
  const query = path.slice(prefix.length + 1)
  if (query.includes('#')) {
    return false
  }
  const params = new URLSearchParams(query)
  const values = params.getAll(param)
  return values.length === 1 && Number(values[0]) === id
}

/**
 * 逐项校验：类型合法 → ID 是正整数 → 路径是站内相对路径 → 命中该类型前缀 → 路径里的 ID 与 id 一致。
 * 任何一项不满足都返回 false。
 */
function isPathAllowed(link: DeepLink): boolean {
  if (!isDeepLinkType(link.type) || !isPositiveIntegerId(link.id)) {
    return false
  }

  const path = link.path
  if (typeof path !== 'string' || path.length === 0 || path.length > MAX_PATH_LENGTH) {
    return false
  }
  // 必须以单个 / 开头：挡掉 http://、//evil.com、javascript:、相对路径
  if (!path.startsWith('/') || path.startsWith('//')) {
    return false
  }
  if (UNSAFE_PATH_PATTERN.test(path) || path.includes('..')) {
    return false
  }

  const rule = PATH_RULES[link.type]
  return rule.idIn === 'segment'
    ? segmentMatches(path, rule.prefix, link.id)
    : queryMatches(path, rule.prefix, rule.idIn, link.id)
}

/**
 * deepLink 唯一出口：组件只调这个函数拿目标路径。
 *
 * @param link     后端返回的 deepLink，允许为空（空数据 / 降级时后端可能给 null）
 * @param fallback 校验失败时的回落路径，默认今日页
 * @returns 校验通过的原路径，或 fallback（永远不会返回非法路径）
 */
export function resolveDeepLink(
  link: DeepLink | null | undefined,
  fallback: string = DEEPLINK_FALLBACK,
): string {
  if (!link || typeof link !== 'object') {
    return fallback
  }
  return isPathAllowed(link) ? link.path : fallback
}
