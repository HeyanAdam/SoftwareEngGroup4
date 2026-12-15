// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import {
  DEEPLINK_FALLBACK,
  DEEP_LINK_TYPES,
  resolveDeepLink,
  type DeepLink,
} from '../deeplink'

/** 六种合法 deepLink（路径取自契约 §3.1 示例） */
const VALID_LINKS: DeepLink[] = [
  { type: 'KNOWLEDGE_POINT', id: 1024, path: '/learn/qa?kp=1024', label: '去搞懂「级数的敛散性」' },
  { type: 'QUESTION', id: 8802, path: '/practice/question/8802' },
  { type: 'DOCUMENT', id: 31, path: '/learn/docs?doc=31' },
  { type: 'TASK', id: 501, path: '/today?task=501' },
  { type: 'SCHOOL', id: 12, path: '/report/schools/12' },
  { type: 'INTERVIEW', id: 7, path: '/practice/interview/7' },
]

function expectFallback(link: unknown, fallback = DEEPLINK_FALLBACK) {
  expect(resolveDeepLink(link as DeepLink)).toBe(fallback)
}

describe('resolveDeepLink：六种合法路径原样放行', () => {
  it.each(VALID_LINKS)('$type → $path', (link) => {
    expect(resolveDeepLink(link)).toBe(link.path)
  })

  it('知识点路径后面带答疑会话参数仍然合法（契约示例：?kp=1024&c=88）', () => {
    const link: DeepLink = { type: 'KNOWLEDGE_POINT', id: 1024, path: '/learn/qa?kp=1024&c=88' }
    expect(resolveDeepLink(link)).toBe('/learn/qa?kp=1024&c=88')
  })

  it('查询参数顺序不影响校验结果', () => {
    const link: DeepLink = { type: 'KNOWLEDGE_POINT', id: 1024, path: '/learn/qa?c=88&kp=1024' }
    expect(resolveDeepLink(link)).toBe('/learn/qa?c=88&kp=1024')
  })

  it('类型清单固定为六种，前端不允许自行扩展', () => {
    expect([...DEEP_LINK_TYPES]).toEqual([
      'KNOWLEDGE_POINT',
      'QUESTION',
      'DOCUMENT',
      'TASK',
      'SCHOOL',
      'INTERVIEW',
    ])
  })
})

describe('resolveDeepLink：空值与降级', () => {
  it('null / undefined / 非对象一律回落到今日页', () => {
    expectFallback(null)
    expectFallback(undefined)
    expectFallback('')
    expectFallback('/learn/qa?kp=1024')
  })

  it('可以指定其它回落路径', () => {
    expect(resolveDeepLink(null, '/practice/wrong')).toBe('/practice/wrong')
  })
})

describe('resolveDeepLink：外部与注入类路径必须被拒绝', () => {
  it('拒绝外部 URL', () => {
    expectFallback({ type: 'KNOWLEDGE_POINT', id: 1, path: 'https://evil.com/learn/qa?kp=1' })
    expectFallback({ type: 'QUESTION', id: 1, path: 'http://evil.com/practice/question/1' })
  })

  it('拒绝 javascript: 伪协议', () => {
    expectFallback({ type: 'QUESTION', id: 1, path: 'javascript:alert(1)' })
    expectFallback({ type: 'QUESTION', id: 1, path: '/javascript:alert(1)' })
  })

  it('拒绝协议相对地址 //evil.com', () => {
    expectFallback({ type: 'QUESTION', id: 1, path: '//evil.com/practice/question/1' })
  })

  it('拒绝不在白名单内的站内路径', () => {
    expectFallback({ type: 'TASK', id: 1, path: '/admin/users' })
    expectFallback({ type: 'TASK', id: 1, path: '/practice/wrong' })
  })

  it('拒绝路径穿越、反斜杠、空白和控制字符', () => {
    expectFallback({ type: 'KNOWLEDGE_POINT', id: 1, path: '/learn/qa?kp=1/../../admin' })
    expectFallback({ type: 'QUESTION', id: 1, path: '/practice/question/\\1' })
    expectFallback({ type: 'KNOWLEDGE_POINT', id: 1, path: '/learn/qa ?kp=1' })
    expectFallback({ type: 'KNOWLEDGE_POINT', id: 1, path: '/learn/qa?kp=1\n' })
  })

  it('拒绝超长路径', () => {
    const longPath = `/learn/qa?kp=1024&pad=${'a'.repeat(600)}`
    expectFallback({ type: 'KNOWLEDGE_POINT', id: 1024, path: longPath })
  })
})

describe('resolveDeepLink：类型、ID 与路径必须自洽', () => {
  it('拒绝未登记的类型', () => {
    expectFallback({ type: 'NOTICE' as never, id: 1, path: '/notices/1' })
  })

  it('拒绝类型与路径前缀不匹配（防止跳错模块）', () => {
    expectFallback({ type: 'QUESTION', id: 1024, path: '/learn/qa?kp=1024' })
    expectFallback({ type: 'KNOWLEDGE_POINT', id: 8802, path: '/practice/question/8802' })
  })

  it('拒绝 ID 与路径里的 ID 不一致', () => {
    expectFallback({ type: 'QUESTION', id: 8803, path: '/practice/question/8802' })
    expectFallback({ type: 'KNOWLEDGE_POINT', id: 1024, path: '/learn/qa?kp=9999' })
  })

  it('拒绝非正整数 ID', () => {
    for (const badId of [0, -1, 1.5, Number.NaN, Number.POSITIVE_INFINITY, '1024', null]) {
      expectFallback({ type: 'KNOWLEDGE_POINT', id: badId as number, path: '/learn/qa?kp=1024' })
    }
  })

  it('拒绝缺失路径字段的 deepLink', () => {
    expectFallback({ type: 'QUESTION', id: 1 } as unknown as DeepLink)
  })

  it('同一路径出现两个同名参数时判为不确定，直接回落', () => {
    expectFallback({ type: 'KNOWLEDGE_POINT', id: 1024, path: '/learn/qa?kp=1024&kp=9999' })
  })
})

describe('resolveDeepLink：返回值永远是可以安全跳转的站内路径', () => {
  const dirtyInputs: unknown[] = [
    null,
    undefined,
    {},
    { type: 'QUESTION' },
    { type: 'QUESTION', id: 1, path: 'javascript:alert(1)' },
    { type: 'QUESTION', id: 1, path: 'https://evil.com' },
    { type: 'SCHOOL', id: 1, path: '//evil.com/report/schools/1' },
    { type: 'INTERVIEW', id: 1, path: '/practice/interview/2' },
  ]

  it.each(dirtyInputs)('非法输入 %o 只回落到站内路径', (input) => {
    const resolved = resolveDeepLink(input as DeepLink)
    expect(resolved).toBe(DEEPLINK_FALLBACK)
    expect(resolved.startsWith('/')).toBe(true)
    expect(resolved).not.toContain('://')
  })
})
