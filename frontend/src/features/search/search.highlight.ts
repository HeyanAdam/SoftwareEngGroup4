/**
 * 服务端高亮清洗（契约 §3.5）
 *
 * 【精读】所属任务：全文检索（前端高亮安全层）。
 * 【精读】文件定位：HighlightText.vue 渲染 v-html 前必经的清洗函数；只保留 <em> 标签、清空所有属性、保留文本内容，并把相邻的 </em><em> 合并。
 * 【精读】答辩要点：高亮标签由 ES 生成、前端只清洗不拼词；用户关键词永远不会进入 HTML，防 XSS。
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
