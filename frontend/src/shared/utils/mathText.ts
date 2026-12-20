import { renderMarkdown } from './markdown'

/**
 * 兼容旧题库的数学文本。
 *
 * 新内容可以直接使用 Markdown / LaTeX（$...$）。部分历史题目以普通文本保存，
 * 例如 ∑(n=1→∞) (1/2)^n、lim(x→0) (sin3x)/x、∬_D e^(x²+y²)。
 * 这里识别这些数学片段并补成 LaTeX，再交给共用 Markdown 渲染器。
 */

const EXPLICIT_RICH_MATH = /\$[^$\n]+\$|\$\$|\\\(|\\\[/

const SUPERSCRIPT_CHARS = '⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ'
const SUBSCRIPT_CHARS = '₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑₒₓₕₖₗₘₙₚₛₜᵢᵣᵤᵥ'

const SUPERSCRIPT_MAP: Record<string, string> = {
  '⁰': '0',
  '¹': '1',
  '²': '2',
  '³': '3',
  '⁴': '4',
  '⁵': '5',
  '⁶': '6',
  '⁷': '7',
  '⁸': '8',
  '⁹': '9',
  '⁺': '+',
  '⁻': '-',
  '⁼': '=',
  '⁽': '(',
  '⁾': ')',
  'ⁿ': 'n',
  'ⁱ': 'i',
}

const SUBSCRIPT_MAP: Record<string, string> = {
  '₀': '0',
  '₁': '1',
  '₂': '2',
  '₃': '3',
  '₄': '4',
  '₅': '5',
  '₆': '6',
  '₇': '7',
  '₈': '8',
  '₉': '9',
  '₊': '+',
  '₋': '-',
  '₌': '=',
  '₍': '(',
  '₎': ')',
  'ₐ': 'a',
  'ₑ': 'e',
  'ₒ': 'o',
  'ₓ': 'x',
  'ₕ': 'h',
  'ₖ': 'k',
  'ₗ': 'l',
  'ₘ': 'm',
  'ₙ': 'n',
  'ₚ': 'p',
  'ₛ': 's',
  'ₜ': 't',
  'ᵢ': 'i',
  'ᵣ': 'r',
  'ᵤ': 'u',
  'ᵥ': 'v',
}

const SYMBOL_MAP: Record<string, string> = {
  '→': '\\to ',
  '←': '\\leftarrow ',
  '↔': '\\leftrightarrow ',
  '∞': '\\infty ',
  '≤': '\\le ',
  '≥': '\\ge ',
  '≠': '\\ne ',
  '≈': '\\approx ',
  '±': '\\pm ',
  '∓': '\\mp ',
  '×': '\\times ',
  '÷': '\\div ',
  '·': '\\cdot ',
  '~': '\\sim ',
  '∑': '\\sum ',
  'Σ': '\\sum ',
  '∏': '\\prod ',
  '∫': '\\int ',
  '∬': '\\iint ',
  '∭': '\\iiint ',
  '∂': '\\partial ',
  '∇': '\\nabla ',
  '∈': '\\in ',
  '∉': '\\notin ',
  '⊂': '\\subset ',
  '⊆': '\\subseteq ',
  '∪': '\\cup ',
  '∩': '\\cap ',
  'α': '\\alpha ',
  'β': '\\beta ',
  'γ': '\\gamma ',
  'δ': '\\delta ',
  'ε': '\\varepsilon ',
  'ζ': '\\zeta ',
  'η': '\\eta ',
  'θ': '\\theta ',
  'λ': '\\lambda ',
  'μ': '\\mu ',
  'ν': '\\nu ',
  'ξ': '\\xi ',
  'π': '\\pi ',
  'ρ': '\\rho ',
  'σ': '\\sigma ',
  'τ': '\\tau ',
  'φ': '\\varphi ',
  'χ': '\\chi ',
  'ψ': '\\psi ',
  'ω': '\\omega ',
  'Γ': '\\Gamma ',
  'Δ': '\\Delta ',
  'Θ': '\\Theta ',
  'Λ': '\\Lambda ',
  'Ξ': '\\Xi ',
  'Π': '\\Pi ',
  'Φ': '\\Phi ',
  'Ψ': '\\Psi ',
  'Ω': '\\Omega ',
}

const ASCII_MATH_CHARS = /^[A-Za-z0-9+\-*/^_=<>|()[\]{}!,.%:\\'~]$/
const RICH_MATH_SIGNAL = /[0-9=+\-*/^_<>|()[\]{}!~%\\]/

function isWideMathChar(char: string): boolean {
  const code = char.codePointAt(0) ?? 0
  return (
    code === 0x00b1 ||
    code === 0x00b2 ||
    code === 0x00b3 ||
    code === 0x00b7 ||
    code === 0x00b9 ||
    code === 0x00d7 ||
    code === 0x00f7 ||
    (code >= 0x0370 && code <= 0x03ff) ||
    (code >= 0x2070 && code <= 0x209f) ||
    (code >= 0x2100 && code <= 0x214f) ||
    (code >= 0x2190 && code <= 0x22ff)
  )
}

function isMathChar(char: string): boolean {
  return ASCII_MATH_CHARS.test(char) || isWideMathChar(char)
}

function looksLikeMath(value: string): boolean {
  if (RICH_MATH_SIGNAL.test(value)) return true
  return Array.from(value).some(isWideMathChar)
}

function mapScriptRun(run: string, map: Record<string, string>): string {
  return Array.from(run, (char) => map[char] ?? char).join('')
}

/** 把 e^(x²+y²) 这类写法中的括号指数改成 TeX 的 ^{...}，并支持嵌套括号 */
function normalizeCaretGroups(input: string): string {
  let output = ''
  for (let index = 0; index < input.length; index += 1) {
    if (input[index] !== '^') {
      output += input[index]
      continue
    }

    if (/[+-]/.test(input[index + 1] ?? '')) {
      const match = /^[+-]\d+/.exec(input.slice(index + 1))
      if (match) {
        output += `^{${match[0]}}`
        index += match[0].length
        continue
      }
    }

    if (input[index + 1] !== '(') {
      output += input[index]
      continue
    }

    let depth = 0
    let end = -1
    for (let cursor = index + 1; cursor < input.length; cursor += 1) {
      if (input[cursor] === '(') depth += 1
      if (input[cursor] === ')') {
        depth -= 1
        if (depth === 0) {
          end = cursor
          break
        }
      }
    }

    if (end === -1) {
      output += input[index]
      continue
    }

    output += `^{${normalizeCaretGroups(input.slice(index + 2, end))}}`
    index = end
  }
  return output
}

/** 转换基础数学符号；不处理函数名，供上下限内部复用 */
function convertSymbols(input: string): string {
  return Array.from(input, (char) => SYMBOL_MAP[char] ?? char).join('')
}

function convertFunctionNames(input: string): string {
  const functions = 'arcsin|arccos|arctan|sin|cos|tan|cot|sec|csc|ln|log|exp|det|max|min'
  return input.replace(
    new RegExp(`(?<![A-Za-z\\\\])(${functions})(?=\\s*[A-Za-z0-9(\\\\])`, 'g'),
    '\\$1 ',
  )
}

function convertNamedLimits(input: string): string {
  let output = input.replace(
    /lim\s*\(([^()]*)\)/gi,
    (_match, condition: string) => `\\lim_{${convertSymbols(condition)}} `,
  )

  output = output.replace(/[∑Σ]\s*\(([^()]*)\)/g, (_match, bounds: string) => {
    const [lower, upper] = bounds.split('→')
    if (upper === undefined) return `\\sum_{${convertSymbols(lower)}} `
    return `\\sum_{${convertSymbols(lower)}}^{${convertSymbols(upper)}} `
  })

  output = output.replace(/[∏Π]\s*\(([^()]*)\)/g, (_match, bounds: string) => {
    const [lower, upper] = bounds.split('→')
    if (upper === undefined) return `\\prod_{${convertSymbols(lower)}} `
    return `\\prod_{${convertSymbols(lower)}}^{${convertSymbols(upper)}} `
  })

  return output
}

function plainMathToLatex(value: string): string {
  let tex = value.trim()

  tex = tex.replace(new RegExp(`[${SUPERSCRIPT_CHARS}]+`, 'g'), (run) => {
    return `^{${mapScriptRun(run, SUPERSCRIPT_MAP)}}`
  })
  tex = tex.replace(new RegExp(`[${SUBSCRIPT_CHARS}]+`, 'g'), (run) => {
    return `_{${mapScriptRun(run, SUBSCRIPT_MAP)}}`
  })
  tex = normalizeCaretGroups(tex)
  tex = convertNamedLimits(tex)
  tex = tex.replace(/√\s*\(([^()]*)\)/g, '\\sqrt{$1}')
  tex = tex.replace(/√\s*([A-Za-z0-9])/g, '\\sqrt{$1}')
  tex = convertSymbols(tex)
  tex = convertFunctionNames(tex)

  // 只有分子、分母都是简单因子时才转成分式，避免把 1+2/x 误解成 (1+2)/x
  tex = tex.replace(
    /\(([A-Za-z0-9\\^{}]+)\/([A-Za-z0-9\\^{}]+)\)/g,
    (_match, numerator: string, denominator: string) =>
      `\\left(\\frac{${numerator}}{${denominator}}\\right)`,
  )
  tex = tex.replace(
    /\[\[([^\[\]]+)\],\[([^\[\]]+)\]\]/g,
    (_match, first: string, second: string) =>
      `\\begin{bmatrix}${first.replace(/,/g, '&')}\\\\${second.replace(/,/g, '&')}\\end{bmatrix}`,
  )

  return tex.replace(/%/g, '\\%')
}

/** 为旧题库的普通数学记法补上 $...$；已有显式 LaTeX 的内容保持原样 */
export function formatMathText(source: string | null | undefined): string {
  if (!source) return ''
  if (EXPLICIT_RICH_MATH.test(source)) return source

  let output = ''
  let index = 0
  while (index < source.length) {
    if (!isMathChar(source[index])) {
      output += source[index]
      index += 1
      continue
    }

    const start = index
    let lastMathEnd = index + 1
    index += 1

    while (index < source.length) {
      if (isMathChar(source[index])) {
        index += 1
        lastMathEnd = index
        continue
      }

      if (/\s/.test(source[index])) {
        let next = index
        while (next < source.length && /\s/.test(source[next])) next += 1
        if (next < source.length && isMathChar(source[next])) {
          index = next
          continue
        }
      }
      break
    }

    const candidate = source.slice(start, lastMathEnd)
    output += looksLikeMath(candidate) ? `$${plainMathToLatex(candidate)}$` : candidate
    index = lastMathEnd
  }

  return output
}

/** Markdown + 自动兼容旧数学记法的安全 HTML */
export function renderMathText(source: string | null | undefined): string {
  return renderMarkdown(formatMathText(source))
}
