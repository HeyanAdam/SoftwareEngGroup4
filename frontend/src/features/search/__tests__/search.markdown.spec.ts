// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { renderSearchSnippet } from '../search.markdown'

describe('renderSearchSnippet', () => {
  it('解析摘要中的标题和行内公式，并保留搜索命中高亮', () => {
    const html = renderSearchSnippet(
      '## 自测问题 $f(x)=\\ln x$ 在 $[1,e]$ 上使用<em>拉格朗日中值定理</em>，求对应的 $\\xi$。',
    )

    expect(html).toContain('<h2')
    expect(html).toContain('class="search-hit"')
    expect(html).toContain('拉格朗日中值定理')
    expect(html).toContain('katex')
    expect(html).not.toContain('##')
    expect(html).not.toContain('$')
  })

  it('解析列表、加粗、代码和块级公式', () => {
    const html = renderSearchSnippet(
      '**结论**\n\n- 第一条\n- `code`\n\n$$\n\\frac{a}{b}\n$$',
    )

    expect(html).toContain('<strong>结论</strong>')
    expect(html).toContain('<ul>')
    expect(html).toContain('<code>code</code>')
    expect(html).toContain('katex-display')
  })

  it('清洗摘要中的原始危险 HTML，但保留 Markdown 渲染结果', () => {
    const html = renderSearchSnippet(
      '<script>alert(1)</script><img src=x onerror="alert(2)">**安全文本** <em>命中</em>',
    )

    expect(html).not.toContain('<script')
    expect(html).not.toContain('<img')
    expect(html).not.toContain('onerror')
    expect(html).toContain('<strong>安全文本</strong>')
    expect(html).toContain('class="search-hit"')
  })
})
