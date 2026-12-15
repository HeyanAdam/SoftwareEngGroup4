/**
 * 知识点树：平铺 → 树、树 → 平铺、稳定 ID 校验。
 * 纯函数，便于单测（成员 C 文档 §12、§19）。
 */
import type { KnowledgePoint } from '../types'

/** 数学一稳定 ID：KP_MATH1_<MODULE>_<3_DIGITS>（契约 §6.1） */
export const KNOWLEDGE_POINT_CODE_PATTERN = /^KP_MATH1_(CALC|LINALG|PROB)_\d{3}$/

/** 其它科目稳定 ID：KP_<科目>_<模块…>_<3位>，与后端 KnowledgeConstants 保持一致 */
export const KNOWLEDGE_POINT_CODE_GENERIC_PATTERN = /^KP_[A-Z0-9]+(?:_[A-Z0-9]+)*_\d{3}$/

export function isValidKnowledgePointCode(code: string): boolean {
  if (!code) return false
  return code.startsWith('KP_MATH1_')
    ? KNOWLEDGE_POINT_CODE_PATTERN.test(code)
    : KNOWLEDGE_POINT_CODE_GENERIC_PATTERN.test(code)
}

/**
 * 平铺列表组装成树。
 * - 父节点不在列表里的节点提升为根，避免整棵子树丢失；
 * - 同级按 sort 升序，sort 相同按 id 升序，保证渲染稳定。
 */
export function buildKnowledgePointTree(list: KnowledgePoint[]): KnowledgePoint[] {
  const byId = new Map<number, KnowledgePoint>()
  list.forEach((item) => {
    byId.set(item.id, { ...item, children: [] })
  })

  const roots: KnowledgePoint[] = []
  list.forEach((item) => {
    const node = byId.get(item.id)
    if (!node) return
    const parent = item.parentId === null ? undefined : byId.get(item.parentId)
    if (parent) {
      parent.children = parent.children ?? []
      parent.children.push(node)
    } else {
      roots.push(node)
    }
  })

  const sortSiblings = (nodes: KnowledgePoint[]): void => {
    nodes.sort((a, b) => a.sort - b.sort || a.id - b.id)
    nodes.forEach((node) => sortSiblings(node.children ?? []))
  }
  sortSiblings(roots)
  return roots
}

/** 树 → 平铺（下拉选择、匹配知识点 ID 时用） */
export function flattenTree(nodes: KnowledgePoint[]): KnowledgePoint[] {
  return nodes.flatMap((node) => [node, ...flattenTree(node.children ?? [])])
}

/** 按 ID 找节点（详情抽屉回显知识点名称） */
export function findKnowledgePoint(
  nodes: KnowledgePoint[],
  id: number,
): KnowledgePoint | null {
  for (const node of nodes) {
    if (node.id === id) return node
    const inChildren = findKnowledgePoint(node.children ?? [], id)
    if (inChildren) return inChildren
  }
  return null
}
