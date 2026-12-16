import { get } from '../../../shared/api/request'
import type {
  CalendarItem,
  NoticeCategory,
  NoticeDetail,
  NoticePageResult,
  NoticeSummary,
} from '../types'

/** 考研日历（GET /kaoyan-calendar）：按年份取，缺省取最新一年 */
export function listCalendar(year?: number): Promise<CalendarItem[]> {
  return get<CalendarItem[]>('/kaoyan-calendar', { params: year ? { year } : {} })
}

/** 通知列表（GET /notices）：只返回已发布，page 从 1 开始 */
export function listNotices(
  category: NoticeCategory | '' = '',
  page = 1,
  size = 10,
): Promise<NoticePageResult<NoticeSummary>> {
  return get<NoticePageResult<NoticeSummary>>('/notices', {
    params: { category: category || undefined, page, size },
  })
}

/** 通知详情（GET /notices/{id}）：未发布的草稿后端返回 404 */
export function getNotice(id: number): Promise<NoticeDetail> {
  return get<NoticeDetail>(`/notices/${id}`)
}
