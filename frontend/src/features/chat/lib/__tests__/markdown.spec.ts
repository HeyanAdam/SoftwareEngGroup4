import { describe, it, expect } from 'vitest'
import { renderChatMarkdown } from '../markdown'

describe('renderChatMarkdown', () => {
  it('解析标题与加粗，不残留 markdown 符号', () => {
    const html = renderChatMarkdown('## 结论\n**加粗** 文本')
    expect(html).toContain('<h2')
    expect(html).toContain('<strong>加粗</strong>')
    expect(html).not.toContain('**')
  })

  it('归一化 \\( \\) 与 \\[ \\] 公式并交给 KaTeX 排版', () => {
    const html = renderChatMarkdown('行内 \\(\\lim_{x\\to 0} x\\) 结束\n\\[\\frac{a}{b}\\]')
    expect(html).not.toContain('\\(')
    expect(html).not.toContain('\\[')
    expect(html).toContain('katex')
  })

  it('过滤内联脚本', () => {
    const html = renderChatMarkdown('正常文本 <script>alert(1)<\/script>')
    expect(html).not.toContain('<script')
  })

  it('兼容 $...$ 与 $$...$$ 定界符', () => {
    const html = renderChatMarkdown('行内 $x^2$ 结束，块级 $$\\frac{a}{b}$$ 收尾')
    expect(html).toContain('katex')
    expect(html).not.toContain('$')
  })

  it('真实答疑样例：标题/加粗/列表/公式块均渲染，无残留符号', () => {
    const source = [
      '**结论**',
      '',
      '1. \\(\\lim_{x\\to 0}\\dfrac{\\sin 3x}{x}=3\\)。',
      '2. 等价无穷小替换只对**乘除因子**安全。',
      '',
      '## 一、求法',
      '',
      '\\[',
      '\\lim_{x\\to 0}\\frac{\\sin 3x}{x}',
      '=\\lim_{x\\to 0}\\frac{\\sin 3x}{3x}\\cdot 3=3',
      '\\]',
    ].join('\n')
    const html = renderChatMarkdown(source)
    expect(html).toContain('<strong>结论</strong>')
    expect(html).toContain('<h2')
    expect(html).toContain('<li>')
    expect(html).toContain('katex')
    expect(html).not.toContain('**')
    expect(html).not.toContain('\\(')
    expect(html).not.toContain('\\[')
  })
})
