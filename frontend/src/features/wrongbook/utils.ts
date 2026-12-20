/** 错题时间展示：服务端返回带时区的 ISO 时间，这里只截取到分钟，保留服务端时间口径 */
export function formatWrongAt(value: string | null | undefined): string {
  if (!value) return '—'
  const matched = /^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2})/.exec(value)
  if (matched) return `${matched[1]} ${matched[2]}`
  return value
}
