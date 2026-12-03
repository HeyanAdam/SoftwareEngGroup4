import type { SearchHit } from './types'

/**
 * 全文搜索本地数据源：后端搜索接口就绪后只需替换 searchLocal 的实现，页面结构不变。
 */
const HITS: SearchHit[] = [
  {
    id: 'kb-1',
    title: '红黑树的性质与插入调整',
    summary:
      '红黑树通过颜色约束维持近似平衡，插入后按父节点与叔节点的颜色分三种情况调整，最坏查找、插入、删除均为 O(log n)。',
    source: '知识库 · 数据结构',
    type: 'kb',
    updatedAt: '2026-11-28',
  },
  {
    id: 'kb-2',
    title: '常见排序算法的时间复杂度对比',
    summary:
      '快速排序平均 O(n log n)，最坏 O(n²)；归并排序稳定且始终 O(n log n)，但需要 O(n) 额外空间；堆排序原地但不稳定。',
    source: '知识库 · 数据结构',
    type: 'kb',
    updatedAt: '2026-11-26',
  },
  {
    id: 'q-1',
    title: '动态规划：最长递增子序列',
    summary:
      '定义 dp[i] 为以第 i 个元素结尾的最长递增子序列长度，转移时枚举 j < i，时间复杂度 O(n²)，配合二分可降到 O(n log n)。',
    source: '题库 · 算法设计',
    type: 'question',
    updatedAt: '2026-11-30',
  },
  {
    id: 'q-2',
    title: '进程调度：时间片轮转的适用场景',
    summary:
      '时间片轮转适合分时系统，响应快、公平，但时间片过小会增加上下文切换开销，过大会退化为先来先服务。',
    source: '题库 · 操作系统',
    type: 'question',
    updatedAt: '2026-11-25',
  },
  {
    id: 'kb-3',
    title: 'TCP 三次握手与四次挥手',
    summary:
      '三次握手确认双方收发能力并同步序号；四次挥手因 TCP 全双工，两个方向需分别关闭，TIME_WAIT 用于保证最后 ACK 可达。',
    source: '知识库 · 计算机网络',
    type: 'kb',
    updatedAt: '2026-11-22',
  },
  {
    id: 'kb-4',
    title: 'Cache 一致性与 MESI 协议',
    summary:
      '多核环境下每个核心有私有 Cache，MESI 用 Modified、Exclusive、Shared、Invalid 四种状态维护一致性，写操作需要总线嗅探。',
    source: '知识库 · 计算机组成',
    type: 'kb',
    updatedAt: '2026-11-20',
  },
  {
    id: 'p-1',
    title: '本周学习计划：数据结构强化',
    summary:
      '周一至周三完成树与图的知识点梳理，周四做题 20 道，周五复盘错题并整理红黑树与动态规划的笔记。',
    source: '学习计划 · 本周',
    type: 'plan',
    updatedAt: '2026-12-01',
  },
  {
    id: 'q-3',
    title: '数据库：事务隔离级别与幻读',
    summary:
      '可重复读通过 MVCC 与间隙锁避免幻读，读已提交只保证语句级一致性，串行化代价最高但最安全。',
    source: '题库 · 数据库',
    type: 'question',
    updatedAt: '2026-11-18',
  },
]

/** 热门搜索词：与本地数据保持可命中 */
export const HOT_KEYWORDS = [
  '红黑树',
  '时间复杂度',
  '动态规划',
  '进程调度',
  'TCP 三次握手',
  'Cache 一致性',
]

const MOCK_DELAY = 320

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/** 本地关键词检索：标题与摘要都参与匹配，忽略大小写 */
export async function searchLocal(keyword: string): Promise<SearchHit[]> {
  const query = keyword.trim().toLowerCase()
  await delay(MOCK_DELAY)
  if (!query) return []
  return HITS.filter(
    (hit) =>
      hit.title.toLowerCase().includes(query) || hit.summary.toLowerCase().includes(query),
  )
}
