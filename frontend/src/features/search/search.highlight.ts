/**
 * 服务端高亮清洗（契约 §3.5）
 *
 * 只允许 <em> 标签：其余标签、属性、脚本一律清掉；
 * 用户关键词永远不拼进 HTML，也不对完整正文做正则高亮。
 */
import DOMPurify from 'dompurify'

export function sanitizeHighlight(html: string | null | undefined): string {
  if (!html) return ''
  return DOMPurify.sanitize(html, {
    ALLOWED_TAGS: ['em'],
    ALLOWED_ATTR: [],
    KEEP_CONTENT: true,
  }).replace(/<\/em><em>/g, '')
}
