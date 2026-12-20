import { renderMarkdown } from '../../shared/utils/markdown'
import { sanitizeHighlight } from './search.highlight'

/**
 * 渲染搜索摘要。
 *
 * 搜索摘要同时包含 Markdown、LaTeX 和服务端生成的 <em> 命中高亮：
 * - 先清洗服务端高亮，只允许 <em> 通过；
 * - 将命中标签换成 mark，避免与 Markdown 的普通斜体混淆；
 * - 再交给共用渲染器解析 Markdown / KaTeX，并做最终消毒。
 */
export function renderSearchSnippet(source: string | null | undefined): string {
  if (!source) return ''
  const withSearchMarks = sanitizeHighlight(source)
    .replace(/<em>/g, '<mark class="search-hit">')
    .replace(/<\/em>/g, '</mark>')
  return renderMarkdown(withSearchMarks)
}
