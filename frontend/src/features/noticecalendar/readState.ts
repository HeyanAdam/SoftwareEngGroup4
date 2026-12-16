/**
 * 资讯页已读状态（成员丁）。
 *
 * 通知是全站广播，学生端没有「已读回执」接口，所以已读只记在本地：
 * 存 ID 列表、只保留最近 200 条，避免 localStorage 无限增长。
 * 逻辑抽成纯函数，组件只管渲染，单测直接验规则。
 */

export const READ_STORAGE_KEY = 'notice-read-ids-v1'
export const READ_KEEP_LIMIT = 200

/** 存储接口只依赖 getItem / setItem，便于测试注入假实现 */
export interface ReadStorage {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
}

function defaultStorage(): ReadStorage | null {
  try {
    return typeof localStorage === 'undefined' ? null : localStorage
  } catch {
    // 隐私模式读 localStorage 会直接抛错
    return null
  }
}

/** 读出已读集合：脏数据一律丢弃，宁可少标已读也不要让页面崩 */
export function loadReadIds(storage: ReadStorage | null = defaultStorage()): Set<number> {
  if (!storage) return new Set()
  try {
    const raw = storage.getItem(READ_STORAGE_KEY)
    if (!raw) return new Set()
    const parsed: unknown = JSON.parse(raw)
    if (!Array.isArray(parsed)) return new Set()
    const clean = parsed.filter(
      (id): id is number => typeof id === 'number' && Number.isInteger(id) && id > 0,
    )
    return new Set(clean)
  } catch {
    return new Set()
  }
}

/** 写回已读集合：按加入顺序截取最近 READ_KEEP_LIMIT 条 */
export function saveReadIds(ids: Iterable<number>, storage: ReadStorage | null = defaultStorage()): void {
  if (!storage) return
  try {
    const tail = [...ids].slice(-READ_KEEP_LIMIT)
    storage.setItem(READ_STORAGE_KEY, JSON.stringify(tail))
  } catch {
    // 存不进去只是角标不准，不影响阅读
  }
}

/** 标记一条已读：已经是已读就原样返回同一个集合，避免无意义的重渲染 */
export function markReadId(current: ReadonlySet<number>, id: number): Set<number> {
  if (!Number.isInteger(id) || id <= 0 || current.has(id)) {
    return current instanceof Set ? current : new Set(current)
  }
  return new Set([...current, id])
}

/** 批量标记（「全部已读」），同样不做无意义的拷贝 */
export function markAllReadIds(current: ReadonlySet<number>, ids: readonly number[]): Set<number> {
  const next = new Set(current)
  let changed = false
  for (const id of ids) {
    if (Number.isInteger(id) && id > 0 && !next.has(id)) {
      next.add(id)
      changed = true
    }
  }
  return changed ? next : current instanceof Set ? current : new Set(current)
}
