import { adminAuthGet, adminGet, adminPost, adminPut } from '../../../../shared/api/request'
import type { NoticeCategory, NoticeDetail, NoticePageResult } from '../../../noticecalendar/types'

/** 后台列表项：比学生端多 publishStatus / updateTime */
export interface NoticeAdminSummary {
  id: number
  title: string
  category: NoticeCategory
  schoolId: number | null
  schoolName: string | null
  summary: string | null
  publishStatus: 'DRAFT' | 'PUBLISHED'
  publishAt: string | null
  updateTime: string | null
}

export interface NoticeSavePayload {
  title: string
  category: string
  schoolId: number | null
  summary: string
  content: string
  /** 原文链接：真实通知必须能点回官方页面 */
  sourceUrl: string
}

/** 后台通知列表（GET /admin/notices）：含 DRAFT */
export function adminListNotices(params: {
  category?: string
  status?: string
  page?: number
  size?: number
}): Promise<NoticePageResult<NoticeAdminSummary>> {
  return adminGet<NoticePageResult<NoticeAdminSummary>>('/notices', { params })
}

/**
 * 通知表单的院校下拉。
 *
 * `/schools` 是学生与后台都可读的公共业务路径，不在 `/admin` 前缀下；
 * 必须仍用后台 axios 实例携带 sa_admin_token，否则纯后台会话会因没有
 * sa_token 被当成学生 401 并跳到登录页。
 */
export function adminListSchoolOptions(): Promise<{
  items: Array<{ id: number; name: string }>
}> {
  return adminAuthGet<{ items: Array<{ id: number; name: string }> }>('/schools', {
    params: { page: 1, size: 100 },
  })
}

export function adminGetNotice(id: number): Promise<NoticeDetail> {
  return adminGet<NoticeDetail>(`/notices/${id}`)
}

export function adminCreateNotice(payload: NoticeSavePayload): Promise<{ noticeId: number }> {
  return adminPost<{ noticeId: number }>('/notices', payload)
}

export function adminUpdateNotice(id: number, payload: NoticeSavePayload): Promise<void> {
  return adminPut<void>(`/notices/${id}`, payload)
}

/** 发布：后端同一事务写 outbox，再由消费者生成站内通知 */
export function adminPublishNotice(id: number): Promise<{ noticeId: number; publishStatus: string }> {
  return adminPost<{ noticeId: number; publishStatus: string }>(`/notices/${id}/publish`)
}
