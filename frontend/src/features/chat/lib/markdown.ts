import { marked } from 'marked'
import katex from 'katex'
import DOMPurify from 'dompurify'

/**
 * 聊天回答的 Markdown + LaTeX 渲染。
 *
 * 流程：
 * 1. 先把 \(...\)、\[...\] 公式抽出来换成占位符（自己掌控定界符，避免 Markdown 解析干扰）；
 * 2. marked 解析标题、加粗、列表、代码、引用等 GFM 语法；
 * 3. 把占位符换回 KaTeX 渲染结果；
 * 4. DOMPurify 过滤 HTML，防止回答内容里夹带脚本。
 *
 * 注意：本工具只用于助手消息。用户自己输入的内容保持纯文本，不走这里。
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

/** 把占位符替换为 KaTeX 渲染 HTML；渲染失败回退为原始公式文本 */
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
 * 把 AI 回答文本渲染成消毒后的 HTML 字符串。
 * 空串直接返回空，避免渲染出空节点。
 */
export function renderChatMarkdown(source: string): string {
  if (!source) return ''
  const { text, blocks } = extractMath(source)
  const rawHtml = marked.parse(text, { async: false }) as string
  const withMath = restoreMath(rawHtml, blocks)
  return DOMPurify.sanitize(withMath, { ADD_TAGS, ADD_ATTR })
}
