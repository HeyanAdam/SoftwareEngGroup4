import { marked } from 'marked'
import katex from 'katex'
import DOMPurify from 'dompurify'

/**
 * 将 Markdown 与 LaTeX 渲染为可安全展示的 HTML。
 *
 * 流程：
 * 1. 先抽取 \(...\)、\[...\]、$...$、$$...$$ 公式，避免 Markdown 解析公式中的符号；
 * 2. marked 解析标题、加粗、列表、代码、引用等 GFM 语法；
 * 3. 用 KaTeX 还原公式占位符；
 * 4. DOMPurify 过滤最终 HTML，防止脚本或事件属性进入页面。
 */

marked.setOptions({ gfm: true, breaks: true })

const PLACEHOLDER_PREFIX = '@@KATEX_'
const PLACEHOLDER_SUFFIX = '@@'

/** KaTeX 输出中可能出现、默认白名单未覆盖的标签 */
const ADD_TAGS = ['annotation', 'semantics']

/** KaTeX / 排版需要放行的属性 */
const ADD_ATTR = ['class', 'style', 'aria-hidden', 'aria-label', 'role', 'encoding']

interface MathBlock {
  tex: string
  display: boolean
}

/** 从文本中提取公式，返回替换占位符后的文本与公式列表 */
function extractMath(source: string): { text: string; blocks: MathBlock[] } {
  const blocks: MathBlock[] = []
  const push = (inner: string, display: boolean) => {
    blocks.push({ tex: inner.trim(), display })
    return `${PLACEHOLDER_PREFIX}${blocks.length - 1}${PLACEHOLDER_SUFFIX}`
  }

  let text = source

  // 块级：先 $$...$$（可跨多行），再 \[...\]
  text = text.replace(/\$\$([\s\S]*?)\$\$/g, (_m, inner: string) => push(inner, true))
  text = text.replace(/\\\[([\s\S]*?)\\\]/g, (_m, inner: string) => push(inner, true))

  // 行内：先 $...$（不跨行、不含 $），再 \(...\)（内容允许含反斜杠）
  text = text.replace(/\$([^\n$]*?)\$/g, (_m, inner: string) => push(inner, false))
  text = text.replace(/\\\(([^\n]*?)\\\)/g, (_m, inner: string) => push(inner, false))

  return { text, blocks }
}

/** 把占位符替换为 KaTeX 渲染 HTML；渲染失败时保留公式原文 */
function restoreMath(html: string, blocks: MathBlock[]): string {
  const placeholderRe = new RegExp(`${PLACEHOLDER_PREFIX}(\\d+)${PLACEHOLDER_SUFFIX}`, 'g')
  return html.replace(placeholderRe, (_m, index: string) => {
    const block = blocks[Number(index)]
    if (!block) return ''
    try {
      return katex.renderToString(block.tex, {
        displayMode: block.display,
        throwOnError: false,
        output: 'html',
      })
    } catch {
      return block.tex
    }
  })
}

/**
 * 把 Markdown + LaTeX 源文本渲染成消毒后的 HTML 字符串。
 * 空串直接返回空，避免渲染出空节点。
 */
export function renderMarkdown(source: string): string {
  if (!source) return ''
  const { text, blocks } = extractMath(source)
  const rawHtml = marked.parse(text, { async: false }) as string
  const withMath = restoreMath(rawHtml, blocks)
  return DOMPurify.sanitize(withMath, { ADD_TAGS, ADD_ATTR })
}
