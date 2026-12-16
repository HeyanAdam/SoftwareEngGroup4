import { get } from '../../../shared/api/request'
import type {
  MajorCompare,
  PageResult,
  SchoolDetail,
  SchoolEvaluation,
  SchoolMajor,
  SchoolQuery,
  SchoolSummary,
  TrendPoint,
} from '../types'

/** 院校列表（GET /schools）：关键词走 ES，省份/层次/专业/最低分走 SQL 过滤 */
export function listSchools(query: SchoolQuery): Promise<PageResult<SchoolSummary>> {
  return get<PageResult<SchoolSummary>>('/schools', {
    params: {
      keyword: query.keyword?.trim() || undefined,
      province: query.province || undefined,
      level: query.level || undefined,
      majorName: query.majorName || undefined,
      minScore: query.minScore ?? undefined,
      page: query.page ?? 1,
      size: query.size ?? 12,
    },
  })
}

/** 院校详情（GET /schools/{schoolId}）：含专业与近三年统计 */
export function getSchoolDetail(schoolId: number): Promise<SchoolDetail> {
  return get<SchoolDetail>(`/schools/${schoolId}`)
}

/** 院校专业详情（GET /school-majors/{id}），deepLink SCHOOL 的落点用它 */
export function getSchoolMajor(schoolMajorId: number): Promise<SchoolMajor> {
  return get<SchoolMajor>(`/school-majors/${schoolMajorId}`)
}

/** 多校对比（GET /schools/compare）：按传入顺序返回 */
export function compareSchools(schoolMajorIds: number[]): Promise<MajorCompare[]> {
  return get<MajorCompare[]>('/schools/compare', {
    params: { schoolMajorIds: schoolMajorIds.join(',') },
  })
}

/** 趋势（GET /school-majors/{id}/trend）：年份升序，缺数据为 null */
export function getMajorTrend(schoolMajorId: number, years = 3): Promise<TrendPoint[]> {
  return get<TrendPoint[]>(`/school-majors/${schoolMajorId}/trend`, { params: { years } })
}

/** 冲稳保评估：level 为 null 表示还没模考，页面要提示而不是默认一个结论 */
export function getMajorEvaluation(schoolMajorId: number): Promise<SchoolEvaluation> {
  return get<SchoolEvaluation>(`/school-majors/${schoolMajorId}/evaluation`)
}
