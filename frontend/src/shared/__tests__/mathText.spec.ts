// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { formatMathText, renderMathText } from '../utils/mathText'

describe('旧题库普通数学记法兼容', () => {
  it('把求和上下限与带括号的指数转成 LaTeX', () => {
    const formatted = formatMathText('计算等比级数 ∑(n=1→∞) (1/2)^n 的和。')

    expect(formatted).toContain('$\\sum_{n=1}^{\\infty')
    expect(formatted).toContain('\\left(\\frac{1}{2}\\right)^n$')
  })

  it.each([
    '当 x→0 时，lim (sin3x)/x 等于（  ）',
    'lim(x→∞) (1+2/x)^x 等于（  ）',
    '级数 ∑(n=1→∞) n!/n^n 的敛散性是（  ）',
    '设 D 为圆域 x²+y²≤4，则 ∬_D 1 dσ 等于（  ）',
    '计算 ∬_D e^(x²+y²) dσ，其中 D: x²+y²≤1。',
    '交换积分次序后，∫₀¹ dx ∫_x¹ f(x,y) dy 等于（  ）',
    '变上限积分 F(x)=∫_a^x f(t)dt 的导数 F\'(x)=f(x)（f 连续）。',
    '矩阵 [[1,1],[0,2]] 可以对角化。',
    '设 E(X)=μ，则 E(aX+b) 等于（  ）',
    '若 X~B(n,p)，则 E(X) 与 D(X) 分别为（  ）',
    '若 P^-1 A P = Λ（Λ 为对角阵），则 A^k 等于（  ）',
  ])('截图同类型题干可正常交给 KaTeX 渲染：%s', (source) => {
    const html = renderMathText(source)

    expect(html).toContain('class="katex"')
    expect(html).not.toContain('class="katex-error"')
  })

  it('已有显式 LaTeX 的内容不重复转换', () => {
    const source = '## 结论 $f(x)=\\ln x$'
    expect(formatMathText(source)).toBe(source)
  })

  it('负数指数会作为一个完整上标', () => {
    expect(formatMathText('若 P^-1 A P = Λ，则 A^k 可求')).toContain('P^{-1}')
  })

  it('解析结果仍经过安全清洗', () => {
    const html = renderMathText('<script>alert(1)</script> x²+y²')
    expect(html).not.toContain('<script')
    expect(html).toContain('katex')
  })
})
