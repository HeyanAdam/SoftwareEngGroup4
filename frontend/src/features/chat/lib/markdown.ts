/**
 * 聊天功能的兼容导出。
 * Markdown + LaTeX 渲染实现已下沉到 shared/utils/markdown，供聊天、搜索摘要等场景共用。
 */
export { renderMarkdown as renderChatMarkdown } from '../../../shared/utils/markdown'
